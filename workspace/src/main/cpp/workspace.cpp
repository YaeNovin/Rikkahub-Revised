#include <jni.h>

#include <algorithm>
#include <cerrno>
#include <csignal>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include <fcntl.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

namespace {
constexpr jint kProcessRunning = INT32_MIN;

void throw_java(JNIEnv *env, const char *class_name, const std::string &message) {
    if (env->ExceptionCheck()) return;
    jclass type = env->FindClass(class_name);
    if (type != nullptr) env->ThrowNew(type, message.c_str());
}

void throw_io(JNIEnv *env, const std::string &message, int error = errno) {
    throw_java(env, "java/io/IOException", message + ": " + std::strerror(error));
}

bool append_utf8(JNIEnv *env, jstring value, std::string *result) {
    if (value == nullptr) {
        throw_java(env, "java/lang/IllegalArgumentException", "Native process argument must not be null");
        return false;
    }
    const jsize length = env->GetStringLength(value);
    const jchar *chars = env->GetStringChars(value, nullptr);
    if (chars == nullptr) return false;
    result->clear();
    result->reserve(static_cast<size_t>(length) * 3);
    for (jsize i = 0; i < length; ++i) {
        uint32_t codepoint = chars[i];
        if (codepoint == 0) {
            env->ReleaseStringChars(value, chars);
            throw_java(env, "java/lang/IllegalArgumentException", "Native process strings cannot contain NUL");
            return false;
        }
        if (codepoint >= 0xD800 && codepoint <= 0xDBFF) {
            if (i + 1 < length && chars[i + 1] >= 0xDC00 && chars[i + 1] <= 0xDFFF) {
                codepoint = 0x10000 + ((codepoint - 0xD800) << 10) + (chars[++i] - 0xDC00);
            } else {
                codepoint = 0xFFFD;
            }
        } else if (codepoint >= 0xDC00 && codepoint <= 0xDFFF) {
            codepoint = 0xFFFD;
        }
        if (codepoint <= 0x7F) {
            result->push_back(static_cast<char>(codepoint));
        } else if (codepoint <= 0x7FF) {
            result->push_back(static_cast<char>(0xC0 | (codepoint >> 6)));
            result->push_back(static_cast<char>(0x80 | (codepoint & 0x3F)));
        } else if (codepoint <= 0xFFFF) {
            result->push_back(static_cast<char>(0xE0 | (codepoint >> 12)));
            result->push_back(static_cast<char>(0x80 | ((codepoint >> 6) & 0x3F)));
            result->push_back(static_cast<char>(0x80 | (codepoint & 0x3F)));
        } else {
            result->push_back(static_cast<char>(0xF0 | (codepoint >> 18)));
            result->push_back(static_cast<char>(0x80 | ((codepoint >> 12) & 0x3F)));
            result->push_back(static_cast<char>(0x80 | ((codepoint >> 6) & 0x3F)));
            result->push_back(static_cast<char>(0x80 | (codepoint & 0x3F)));
        }
    }
    env->ReleaseStringChars(value, chars);
    return true;
}

bool copy_array(JNIEnv *env, jobjectArray values, std::vector<std::string> *result) {
    if (values == nullptr) return true;
    const jsize count = env->GetArrayLength(values);
    result->reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        auto value = static_cast<jstring>(env->GetObjectArrayElement(values, i));
        std::string converted;
        const bool valid = append_utf8(env, value, &converted);
        if (value != nullptr) env->DeleteLocalRef(value);
        if (!valid) return false;
        result->push_back(std::move(converted));
    }
    return true;
}

bool make_pipe(int descriptors[2]) {
    if (pipe(descriptors) != 0) return false;
    if (fcntl(descriptors[0], F_SETFD, FD_CLOEXEC) == -1 ||
        fcntl(descriptors[1], F_SETFD, FD_CLOEXEC) == -1) {
        const int saved = errno;
        close(descriptors[0]);
        close(descriptors[1]);
        descriptors[0] = descriptors[1] = -1;
        errno = saved;
        return false;
    }
    return true;
}

void close_pair(int descriptors[2]) {
    for (int &fd : *reinterpret_cast<int (*)[2]>(descriptors)) {
        if (fd >= 0) close(fd);
        fd = -1;
    }
}

void report_child_error(int fd, int error) {
    const char *data = reinterpret_cast<const char *>(&error);
    size_t remaining = sizeof(error);
    while (remaining > 0) {
        const ssize_t count = write(fd, data + sizeof(error) - remaining, remaining);
        if (count > 0) remaining -= static_cast<size_t>(count);
        else if (count < 0 && errno == EINTR) continue;
        else break;
    }
    _exit(127);
}

void close_all(int in[2], int out[2], int err[2], int exec_error[2]) {
    close_pair(in);
    close_pair(out);
    close_pair(err);
    close_pair(exec_error);
}

bool read_exec_result(int fd, int *child_error) {
    char *destination = reinterpret_cast<char *>(child_error);
    size_t received = 0;
    while (received < sizeof(*child_error)) {
        const ssize_t count = read(fd, destination + received, sizeof(*child_error) - received);
        if (count == 0) return received == 0;
        if (count < 0 && errno == EINTR) continue;
        if (count < 0) return false;
        received += static_cast<size_t>(count);
    }
    return false;
}

jint status_code(int status) {
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return 255;
}

}  // namespace

extern "C" JNIEXPORT jintArray JNICALL
Java_me_rerere_workspace_NativeWorkspaceProcess_nativeSpawn(
        JNIEnv *env, jclass, jstring command, jobjectArray args, jstring cwd, jobjectArray environment) {
    std::string executable;
    std::string working_directory;
    std::vector<std::string> java_args;
    std::vector<std::string> java_environment;
    if (!append_utf8(env, command, &executable) || !append_utf8(env, cwd, &working_directory) ||
        !copy_array(env, args, &java_args) || !copy_array(env, environment, &java_environment)) return nullptr;
    if (executable.empty()) {
        throw_java(env, "java/lang/IllegalArgumentException", "Native process command is empty");
        return nullptr;
    }

    std::vector<char *> argv;
    argv.reserve(java_args.size() + 2);
    argv.push_back(const_cast<char *>(executable.c_str()));
    for (auto &argument : java_args) argv.push_back(const_cast<char *>(argument.c_str()));
    argv.push_back(nullptr);

    std::vector<char *> envp;
    envp.reserve(java_environment.size() + 1);
    for (auto &entry : java_environment) {
        const size_t equals = entry.find('=');
        if (equals == std::string::npos || equals == 0) {
            throw_java(env, "java/lang/IllegalArgumentException", "Invalid native process environment entry");
            return nullptr;
        }
        envp.push_back(const_cast<char *>(entry.c_str()));
    }
    envp.push_back(nullptr);

    int input_pipe[2] = {-1, -1};
    int output_pipe[2] = {-1, -1};
    int error_pipe[2] = {-1, -1};
    int exec_pipe[2] = {-1, -1};
    if (!make_pipe(input_pipe) || !make_pipe(output_pipe) || !make_pipe(error_pipe) || !make_pipe(exec_pipe)) {
        const int saved = errno;
        close_all(input_pipe, output_pipe, error_pipe, exec_pipe);
        throw_io(env, "Unable to create workspace process pipes", saved);
        return nullptr;
    }

    const pid_t pid = fork();
    if (pid < 0) {
        const int saved = errno;
        close_all(input_pipe, output_pipe, error_pipe, exec_pipe);
        throw_io(env, "Unable to fork workspace process", saved);
        return nullptr;
    }

    if (pid == 0) {
        close(input_pipe[1]);
        close(output_pipe[0]);
        close(error_pipe[0]);
        close(exec_pipe[0]);
        if (setpgid(0, 0) != 0) report_child_error(exec_pipe[1], errno);
        if (dup2(input_pipe[0], STDIN_FILENO) < 0 ||
            dup2(output_pipe[1], STDOUT_FILENO) < 0 ||
            dup2(error_pipe[1], STDERR_FILENO) < 0) report_child_error(exec_pipe[1], errno);
        close(input_pipe[0]);
        close(output_pipe[1]);
        close(error_pipe[1]);
        if (!working_directory.empty() && chdir(working_directory.c_str()) != 0) {
            report_child_error(exec_pipe[1], errno);
        }
        struct sigaction action = {};
        action.sa_handler = SIG_DFL;
        sigemptyset(&action.sa_mask);
        sigaction(SIGINT, &action, nullptr);
        sigaction(SIGTERM, &action, nullptr);
        sigaction(SIGHUP, &action, nullptr);
        sigaction(SIGPIPE, &action, nullptr);
        sigset_t signals;
        sigemptyset(&signals);
        sigprocmask(SIG_SETMASK, &signals, nullptr);
        execve(executable.c_str(), argv.data(), envp.data());
        report_child_error(exec_pipe[1], errno);
    }

    close(input_pipe[0]); input_pipe[0] = -1;
    close(output_pipe[1]); output_pipe[1] = -1;
    close(error_pipe[1]); error_pipe[1] = -1;
    close(exec_pipe[1]); exec_pipe[1] = -1;
    // Child setpgid is authoritative; this closes the parent/child scheduling race.
    if (setpgid(pid, pid) != 0 && errno != EACCES && errno != ESRCH) {
        const int saved = errno;
        kill(-pid, SIGKILL);
        close_all(input_pipe, output_pipe, error_pipe, exec_pipe);
        waitpid(pid, nullptr, 0);
        throw_io(env, "Unable to create workspace process group", saved);
        return nullptr;
    }
    int child_error = 0;
    const bool exec_succeeded = read_exec_result(exec_pipe[0], &child_error);
    close(exec_pipe[0]); exec_pipe[0] = -1;
    if (!exec_succeeded) {
        kill(-pid, SIGKILL);
        close_all(input_pipe, output_pipe, error_pipe, exec_pipe);
        waitpid(pid, nullptr, 0);
        throw_io(env, "Unable to execute workspace command", child_error == 0 ? errno : child_error);
        return nullptr;
    }

    jint descriptors[4] = {static_cast<jint>(pid), input_pipe[1], output_pipe[0], error_pipe[0]};
    jintArray result = env->NewIntArray(4);
    if (result == nullptr) {
        kill(-pid, SIGKILL);
        close_all(input_pipe, output_pipe, error_pipe, exec_pipe);
        waitpid(pid, nullptr, 0);
        return nullptr;
    }
    env->SetIntArrayRegion(result, 0, 4, descriptors);
    if (env->ExceptionCheck()) {
        kill(-pid, SIGKILL);
        close_all(input_pipe, output_pipe, error_pipe, exec_pipe);
        waitpid(pid, nullptr, 0);
        return nullptr;
    }
    input_pipe[1] = output_pipe[0] = error_pipe[0] = -1;
    return result;
}

extern "C" JNIEXPORT jint JNICALL
Java_me_rerere_workspace_NativeWorkspaceProcess_nativeWaitFor(JNIEnv *env, jclass, jint process_id, jlong timeout_millis) {
    if (process_id <= 1 || timeout_millis < 0) {
        throw_java(env, "java/lang/IllegalArgumentException", "Invalid workspace process wait arguments");
        return 255;
    }
    const int64_t timeout_ns = static_cast<int64_t>(timeout_millis) * 1000000LL;
    struct timespec start{};
    clock_gettime(CLOCK_MONOTONIC, &start);
    while (true) {
        int status = 0;
        const pid_t waited = waitpid(process_id, &status, WNOHANG);
        if (waited == process_id) {
            // Clean up background children that inherited the command's descriptors.
            kill(-process_id, SIGTERM);
            return status_code(status);
        }
        if (waited < 0) {
            if (errno == EINTR) continue;
            throw_io(env, "Unable to reap workspace process");
            return 255;
        }
        if (timeout_ns == 0) return kProcessRunning;
        struct timespec now{};
        clock_gettime(CLOCK_MONOTONIC, &now);
        int64_t elapsed = (now.tv_sec - start.tv_sec) * 1000000000LL + (now.tv_nsec - start.tv_nsec);
        if (elapsed >= timeout_ns) return kProcessRunning;
        const int64_t sleep_ns = std::min<int64_t>(10000000LL, timeout_ns - elapsed);
        struct timespec pause{
            static_cast<time_t>(sleep_ns / 1000000000LL),
            static_cast<long>(sleep_ns % 1000000000LL),
        };
        while (nanosleep(&pause, &pause) != 0 && errno == EINTR) {
            if (env->ExceptionCheck()) return kProcessRunning;
        }
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_me_rerere_workspace_NativeWorkspaceProcess_nativeSignalGroup(JNIEnv *env, jclass, jint process_id, jint signal) {
    // Signal 0 is used as a side-effect-free process-group existence probe.
    if (process_id <= 1 || (signal != 0 && signal != SIGTERM && signal != SIGKILL)) {
        throw_java(env, "java/lang/IllegalArgumentException", "Invalid workspace process signal");
        return JNI_FALSE;
    }
    if (kill(-process_id, signal) == 0) return JNI_TRUE;
    if (errno == ESRCH) return JNI_FALSE;
    throw_io(env, "Unable to signal workspace process group");
    return JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_me_rerere_workspace_NativeWorkspaceProcess_nativeClose(JNIEnv *, jclass, jint fd) {
    if (fd >= 0) close(fd);
}
