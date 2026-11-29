package me.rerere.rikkahub.utils

import android.content.Context
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object EmojiUtils {
    fun loadEmoji(context: Context): EmojiData {
        return context.assets.open("emoji/categories.with.modifiers.min.json")
            .bufferedReader()
            .use { parseEmojiJson(it.readText()) }
    }

    internal fun parseEmojiJson(text: String): EmojiData {
                val json = JsonInstant.parseToJsonElement(text).jsonObject

                val version = json["@version"]?.jsonPrimitive?.content ?: "unknown"
                val categories = json["emojis"]!!.jsonObject.map { (categoryName, categoryObject) ->
                    val subCategories =
                        categoryObject.jsonObject.map { (subCategoryName, subCategoryObject) ->
                            val emojis =
                                subCategoryObject.jsonArray.map { emojiObject ->
                                    val name = emojiObject.jsonObject["name"]?.jsonPrimitive?.content ?: "unknown"
                                    val emoji = emojiObject.jsonObject["emoji"]?.jsonPrimitive?.content ?: "unknown"
                                    val code =
                                        emojiObject.jsonObject["code"]?.jsonArray?.map { it.jsonPrimitive.content }
                                            ?: emptyList()

                                    Emoji(
                                        name = name,
                                        emoji = emoji,
                                        code = code
                                    )
                                }

                            EmojiSubCategory(
                                name = subCategoryName,
                                emojis = emojis
                            )
                        }

                    EmojiCategory(
                        name = categoryName,
                        subCategories = subCategories
                    )
                }

                return EmojiData(version, categories)
    }

    /**
     * 将Unicode code points转换为emoji字符
     */
    fun codeToEmoji(codes: List<String>): String {
        return codes.joinToString("") { code ->
            val codePoint = code.toInt(16)
            String(Character.toChars(codePoint))
        }
    }

    /**
     * 检查两个emoji是否是同一个基础emoji的不同变体
     * 通过比较它们的基础code点（忽略肤色修饰符）来判断
     */
    fun areEmojiVariants(emoji1: Emoji, emoji2: Emoji): Boolean {
        val baseCodes1 = baseCodes(emoji1)
        val baseCodes2 = baseCodes(emoji2)

        return baseCodes1 == baseCodes2 && baseCodes1.isNotEmpty()
    }

    /**
     * 将emoji列表按变体分组
     * 返回Map，key是基础emoji（通常是第一个变体），value是所有变体的列表
     */
    fun groupEmojisByVariants(emojis: List<Emoji>): Map<Emoji, List<Emoji>> {
        // One pass over sequences; sorting is restricted to each small skin-tone family.
        val groups = linkedMapOf<List<String>, MutableList<Emoji>>()
        emojis.distinctBy { it.emoji }.forEach { emoji ->
            val base = baseCodes(emoji).ifEmpty { emoji.code }
            groups.getOrPut(base) { mutableListOf() }.add(emoji)
        }
        return groups.values.associate { variants ->
            val ordered = variants.sortedBy { emoji ->
                emoji.code.filter { it.uppercase() in skinToneModifiers }.joinToString("-") { it.uppercase() }
            }
            ordered.first() to ordered
        }
    }

    private val skinToneModifiers = setOf("1F3FB", "1F3FC", "1F3FD", "1F3FE", "1F3FF")
    private fun baseCodes(emoji: Emoji): List<String> = emoji.code.map { it.uppercase() }
        .filterNot { it in skinToneModifiers || it == "FE0F" }
}

data class EmojiData(
    val version: String,
    val categories: List<EmojiCategory>,
) {
    private val grouped by lazy { EmojiUtils.groupEmojisByVariants(categories.flatMap { it.subCategories }.flatMap { it.emojis }) }
    /**
     * 获取所有emoji的变体分组
     */
    fun getAllEmojiVariants(): Map<Emoji, List<Emoji>> {
        return grouped
    }
}

data class EmojiCategory(
    val name: String,
    val subCategories: List<EmojiSubCategory>,
) {
    private val grouped by lazy { EmojiUtils.groupEmojisByVariants(subCategories.flatMap { it.emojis }) }
    /**
     * 获取该分类下所有emoji的变体分组
     */
    fun getEmojiVariants(): Map<Emoji, List<Emoji>> {
        return grouped
    }
}

data class EmojiSubCategory(
    val name: String,
    val emojis: List<Emoji>,
)

data class Emoji(
    val name: String,
    val emoji: String,
    val code: List<String>, // Unicode code points (for example, ["1F600"] for grinning face)
)
