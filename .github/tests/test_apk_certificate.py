import importlib.util
from pathlib import Path
import unittest


spec = importlib.util.spec_from_file_location(
    'apk_certificate', Path(__file__).parents[1] / 'scripts/check-apk-certificate.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class ApkCertificateTest(unittest.TestCase):
    expected = '12' * 32

    def test_legacy_signer_output(self):
        module.check(f'Signer #1 certificate SHA-256 digest: {self.expected}\n', self.expected)

    def test_sdk37_scheme_signer_output(self):
        module.check(f'V2 Signer: certificate SHA-256 digest: {self.expected.upper()}\r\n'
                     f'V3.1 Signer: certificate SHA-256 digest: {self.expected}\n', self.expected)

    def test_an_additional_different_signer_is_rejected(self):
        with self.assertRaises(ValueError):
            module.check(f'Signer #1 certificate SHA-256 digest: {self.expected}\n'
                         f'Signer #2 certificate SHA-256 digest: {"34" * 32}\n', self.expected)

    def test_public_key_fingerprint_is_not_a_certificate(self):
        with self.assertRaises(ValueError):
            module.check(f'Signer #1 public key SHA-256 digest: {self.expected}\n', self.expected)

    def test_empty_or_malformed_fingerprints_are_rejected(self):
        for output in ['', 'V2 Signer: certificate SHA-256 digest: 1234\n']:
            with self.subTest(output=output), self.assertRaises(ValueError):
                module.check(output, self.expected)


if __name__ == '__main__':
    unittest.main()
