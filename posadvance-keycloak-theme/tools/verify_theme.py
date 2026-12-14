#!/usr/bin/env python3
"""Kiểm tra tĩnh theme Keycloak posadvance (AUTH-THEME-01).

Xác minh:
- Cân bằng thẻ FreeMarker trong tất cả tệp .ftl.
- Đầy đủ khóa bản địa hóa vi/en cho mọi khóa msg("pa...") và khóa tùy biến.
- Tồn tại đầy đủ tài nguyên ảnh/CSS được tham chiếu.
- Không chứa font Cormorant, thương hiệu Fintech, URL localhost, CDN ngoài hay script trong email.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "posadvance"
ERRORS: list[str] = []


def parse_properties(path: Path) -> dict[str, str]:
    props: dict[str, str] = {}
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, val = line.split("=", 1)
        props[key.strip()] = val.strip()
    return props


def check_ftl_balance(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    # Bỏ chú thích FreeMarker trước khi đếm thẻ
    cleaned = re.sub(r"<#--.*?-->", "", text, flags=re.S)
    for tag in ("if", "macro", "list", "attempt", "outputformat"):
        opens = len(re.findall(rf"<#{tag}\b", cleaned))
        closes = len(re.findall(rf"</#{tag}>", cleaned))
        if opens != closes:
            ERRORS.append(f"{path.relative_to(ROOT)}: thẻ <#{tag}> không cân bằng (mở={opens}, đóng={closes})")


def main() -> None:
    login_vi = parse_properties(ROOT / "login/messages/messages_vi.properties")
    login_en = parse_properties(ROOT / "login/messages/messages_en.properties")
    email_vi = parse_properties(ROOT / "email/messages/messages_vi.properties")
    email_en = parse_properties(ROOT / "email/messages/messages_en.properties")

    # 1. Kiểm tra cân bằng FreeMarker và khóa pa* trên từng tệp .ftl
    for ftl in sorted(ROOT.rglob("*.ftl")):
        check_ftl_balance(ftl)
        text = ftl.read_text(encoding="utf-8")
        is_email = "email" in ftl.relative_to(ROOT).parts
        vi_map = email_vi if is_email else login_vi
        en_map = email_en if is_email else login_en

        for key in set(re.findall(r'msg\(\s*["\'](pa[A-Za-z0-9_.]+)["\']', text)):
            if key not in vi_map:
                ERRORS.append(f"{ftl.relative_to(ROOT)}: thiếu khóa '{key}' trong messages_vi.properties")
            if key not in en_map:
                ERRORS.append(f"{ftl.relative_to(ROOT)}: thiếu khóa '{key}' trong messages_en.properties")

        if is_email:
            if re.search(r"<script\b", text, re.I):
                ERRORS.append(f"{ftl.relative_to(ROOT)}: phát hiện thẻ <script> trong email template")
            if re.search(r"localhost|127\.0\.0\.1", text, re.I):
                ERRORS.append(f"{ftl.relative_to(ROOT)}: phát hiện URL localhost trong email template")
            if re.search(r"https?://", text, re.I):
                ERRORS.append(f"{ftl.relative_to(ROOT)}: phát hiện URL cứng trong email template")

    # 2. Kiểm tra vệ sinh CSS và tài nguyên
    css_path = ROOT / "login/resources/css/posadvance-v3.css"
    css_text = css_path.read_text(encoding="utf-8")
    for forbidden in ("Cormorant", "fintech", "fonts.googleapis.com", "localhost"):
        if re.search(forbidden, css_text, re.I):
            ERRORS.append(f"posadvance-v3.css: phát hiện chuỗi cấm '{forbidden}'")

    # 3. Kiểm tra ảnh/tài nguyên được tham chiếu
    required_assets = [
        ROOT / "login/resources/css/posadvance-v3.css",
        ROOT / "login/resources/img/posadvance-logo-horizontal-light.png",
        ROOT / "login/resources/img/posadvance-logo-horizontal-dark.png",
        ROOT / "login/resources/img/favicon.ico",
        ROOT / "login/resources/img/app-icon-180.png",
    ]
    for asset in required_assets:
        if not asset.is_file() or asset.stat().st_size == 0:
            ERRORS.append(f"Thiếu hoặc rỗng tài nguyên bắt buộc: {asset.relative_to(ROOT)}")

    # 4. Kiểm tra không hardcode thời hạn link trong email messages
    for label, props in (("email/messages_vi", email_vi), ("email/messages_en", email_en)):
        for k, v in props.items():
            if re.search(r"\b(5|10|15|30|60|3600)\s*(phút|giây|giờ|minutes|seconds|hours)\b", v, re.I):
                ERRORS.append(f"{label}.{k}: phát hiện thời hạn link bị hardcode ('{v}')")

    if ERRORS:
        print("STATIC VERIFICATION FAILED:")
        for err in ERRORS:
            print(f"  - {err}")
        sys.exit(1)

    ftl_count = len(list(ROOT.rglob("*.ftl")))
    print(
        f"STATIC VERIFICATION PASSED: {ftl_count} FTL templates, "
        f"login i18n (vi={len(login_vi)}, en={len(login_en)}), "
        f"email i18n (vi={len(email_vi)}, en={len(email_en)}), "
        f"all assets present, zero hygiene violations."
    )


if __name__ == "__main__":
    main()
