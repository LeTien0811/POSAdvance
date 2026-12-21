from django.test import SimpleTestCase

from .intent import contains_tax_claim, is_social_greeting, resolve_request_type


class IntentPolicyTests(SimpleTestCase):
    def test_tax_priority_including_legacy_and_vietnamese_normalization(self):
        phrases = ("Xin chào, VAT hiện hành?", "hóa đơn", "Mức doanh thu", "Điều luật?",
                   "tính trực tiếp", "hoá đơn", "THUẾ", "ＶＡＴ", "khấu-trừ", "hướng dẫn kê khai")
        for phrase in phrases:
            for mode in ("AUTO", "CHAT"):
                with self.subTest(phrase=phrase, mode=mode):
                    self.assertEqual(resolve_request_type(mode, phrase), "TAX_RAG")

    def test_greeting_is_anchored_and_not_a_fallback_for_tax(self):
        self.assertTrue(is_social_greeting("Bạn có thể làm gì?"))
        self.assertTrue(is_social_greeting("Xin chào! 👋"))
        self.assertFalse(is_social_greeting("Xin chào, VAT hiện hành?"))
        self.assertFalse(is_social_greeting("Xin chào, viết giúp mô tả sản phẩm"))
        self.assertEqual(resolve_request_type("AUTO", "Viết lời mời dự tiệc"), "CHAT")


    def test_output_allows_operational_invoice_and_revenue_navigation(self):
        self.assertFalse(contains_tax_claim("Tạo đơn tại POS, xác nhận thanh toán rồi in hóa đơn. Xem doanh thu ở Báo cáo."))
        self.assertFalse(contains_tax_claim("Bạn có thể xem cột VAT trên hóa đơn."))

    def test_output_blocks_tax_amounts_rates_and_unsupported_legal_guidance(self):
        for value in ("Mức thuế VAT luôn là 8%.", "Hàng này không chịu thuế GTGT.",
                      "Thuế phải nộp 3 triệu đồng.", "Theo Điều 2 Nghị định 123, làm như sau:",
                      "VAT: 8%", "Hạn kê khai là ngày 20 hàng tháng."):
            with self.subTest(value=value):
                self.assertTrue(contains_tax_claim(value))
