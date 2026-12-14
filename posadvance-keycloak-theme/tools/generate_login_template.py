#!/usr/bin/env python3
"""Sinh login/template.ftl cho theme posadvance v3 (AUTH-THEME-03) từ template chính thức Keycloak 26.8.2.

Cải tiến trực quan (Minimalist Business SaaS):
- Header riêng độc lập (.pa-topbar): logo POSAdvance bên trái, duy nhất 1 nút "Về trang chủ" bên phải.
- Căn giữa toàn bộ nội dung với bố cục 2 cột cân đối trên desktop (>=1024px) và ưu tiên form trên mobile.
- Khu vực đăng ký tài khoản rõ ràng cho Merchant Portal:
  * Khi Realm cho phép đăng ký -> nút outline "Đăng ký tài khoản" dùng native url.registrationUrl.
  * Khi Realm tắt đăng ký -> thông báo trạng thái chưa khả dụng, không tạo link giả.
  * System Portal -> không hiển thị self-registration.
- Bảo toàn tuyệt đối form actions, hidden inputs, OTP/MFA, User Profile và session scripts của Keycloak 26.8.2.
"""
import sys
from pathlib import Path

src = Path(sys.argv[1])
dst = Path(sys.argv[2])
text = src.read_text(encoding="utf-8").replace("\r\n", "\n")

old_body = """<body id="keycloak-bg" class="${properties.kcBodyClass!}" data-page-id="login-${pageId}">
<div class="${properties.kcLogin!}">
  <div class="${properties.kcLoginContainer!}">
    <header id="kc-header" class="pf-v5-c-login__header">
      <div id="kc-header-wrapper"
              class="pf-v5-c-brand">${kcSanitize(msg("loginTitleHtml",(realm.displayNameHtml!'')))?no_esc}</div>
    </header>
"""

new_body = """<#-- POSAdvance AUTH-THEME-03 (v3): xác định Home URL đáng tin cậy theo allowlist cố định, chống open redirect. -->
<#assign paAllowedOrigins = [
  "https://banhangso.duckdns.org",
  "https://admin-banhangso.duckdns.org",
  "http://localhost:4200",
  "http://localhost:4201"
]>
<#assign paMerchantCloud = "https://banhangso.duckdns.org">
<#assign paSystemCloud = "https://admin-banhangso.duckdns.org">
<#assign paMerchantLocal = "http://localhost:4200">
<#assign paSystemLocal = "http://localhost:4201">
<#assign paRawBase = (client?? && client.baseUrl?has_content)?then(client.baseUrl?trim, "")>
<#assign paClientId = (client?? && client.clientId?has_content)?then(client.clientId?lower_case, "")>
<#assign paLoginUrlStr = (url?? && url.loginUrl?has_content)?then(url.loginUrl?trim, "")>
<#assign paIsLocalEnv = paLoginUrlStr?starts_with("http://localhost") || paLoginUrlStr?starts_with("http://127.0.0.1")>
<#assign paHomeUrl = "">
<#list paAllowedOrigins as origin>
  <#if paRawBase == origin || paRawBase?starts_with(origin + "/")>
    <#assign paHomeUrl = origin>
  </#if>
</#list>
<#assign paIsSystemPortal = (paHomeUrl == paSystemCloud) || (paHomeUrl == paSystemLocal) || paClientId?contains("system")>
<#if !paHomeUrl?has_content>
  <#if paIsSystemPortal>
    <#assign paHomeUrl = paIsLocalEnv?then(paSystemLocal, paSystemCloud)>
  <#else>
    <#assign paHomeUrl = paIsLocalEnv?then(paMerchantLocal, paMerchantCloud)>
  </#if>
</#if>
<#assign paIsRegisterPage = (pageId == "register.ftl" || pageId == "register")>
<#assign paIsLoginPage = (pageId == "login.ftl" || pageId == "login")>
<#assign paIsResetPage = (pageId == "login-reset-password.ftl" || pageId == "login-reset-password")>
<#assign paCanSelfRegister = (!paIsSystemPortal) && (realm?? && (realm.password!true) && (realm.registrationAllowed!false) && !(registrationDisabled??)) && (url?? && url.registrationUrl?has_content)>

<body id="keycloak-bg" class="${properties.kcBodyClass!} ${paIsSystemPortal?then('pa-portal-system', 'pa-portal-merchant')}" data-page-id="login-${pageId}">
<div class="pa-page-shell">
  <!-- Header riêng: logo POSAdvance bên trái, duy nhất một nút Về trang chủ bên phải -->
  <header class="pa-topbar" role="banner">
    <div class="pa-topbar-inner">
      <a href="${paHomeUrl}" class="pa-topbar-brand" aria-label="${msg('paBackToHome')}">
        <img class="pa-topbar-logo" src="${url.resourcesPath}/img/posadvance-logo-horizontal-light.png"
             alt="${msg("paBrandName")}" width="210" height="42">
      </a>
      <a id="pa-back-home-link" href="${paHomeUrl}" class="pa-topbar-home">
        <span aria-hidden="true">&larr;</span>
        <span>${msg("paBackToHome")}</span>
      </a>
    </div>
  </header>

  <div class="pa-main-stage">
    <div class="pa-stage-grid">
      <aside class="pa-intro-col" aria-label="${msg('paBrandName')}">
        <p class="pa-intro-eyebrow">${msg("paBrandEyebrow")}</p>
        <h2 class="pa-intro-headline">${msg("paBrandHeadline")}</h2>
        <p class="pa-intro-text">${msg("paBrandText")}</p>
        <ul class="pa-intro-points">
          <li>${msg("paBrandPoint1")}</li>
          <li>${msg("paBrandPoint2")}</li>
          <li>${msg("paBrandPoint3")}</li>
        </ul>
      </aside>
      <div class="pa-form-col">
"""

old_form = """        <#nested "form">
"""
new_form = """        <#-- POSAdvance: hiển thị chính sách mật khẩu hiện hành của Realm (chỉ đọc, không thay đổi policy). -->
        <#attempt>
          <#if passwordPolicies?? && ((pageId == "login-update-password.ftl" || pageId == "login-update-password") || ((pageId == "register.ftl" || pageId == "register") && (passwordRequired?? && passwordRequired)))>
            <#assign paMinLength = (passwordPolicies.length)!-1>
            <#assign paDigits = (passwordPolicies.digits)!-1>
            <#assign paLower = (passwordPolicies.lowerCase)!-1>
            <#assign paUpper = (passwordPolicies.upperCase)!-1>
            <#assign paSpecial = (passwordPolicies.specialChars)!-1>
            <#if (paMinLength?string?number > 0) || (paDigits?string?number > 0) || (paLower?string?number > 0) || (paUpper?string?number > 0) || (paSpecial?string?number > 0)>
              <div class="pa-password-policy" id="pa-password-policy">
                <p class="pa-password-policy-title">${msg("paPasswordPolicyTitle")}</p>
                <ul>
                  <#if (paMinLength?string?number > 0)><li>${msg("paPasswordPolicyLength", paMinLength)}</li></#if>
                  <#if (paUpper?string?number > 0)><li>${msg("paPasswordPolicyUpper", paUpper)}</li></#if>
                  <#if (paLower?string?number > 0)><li>${msg("paPasswordPolicyLower", paLower)}</li></#if>
                  <#if (paDigits?string?number > 0)><li>${msg("paPasswordPolicyDigits", paDigits)}</li></#if>
                  <#if (paSpecial?string?number > 0)><li>${msg("paPasswordPolicySpecial", paSpecial)}</li></#if>
                </ul>
              </div>
            </#if>
          </#if>
        <#recover>
        </#attempt>

        <#nested "form">
"""

old_footer = """        <div class="${properties.kcLoginMainFooter!}">
            <@loginFooter.content/>
        </div>
    </main>
  </div>
</div>
"""
new_footer = """        <div class="${properties.kcLoginMainFooter!} pa-card-footer">
          <#if paIsLoginPage && !paIsSystemPortal>
            <div class="pa-register-box" id="pa-register-box">
              <p class="pa-register-prompt">${msg("noAccount")}</p>
              <#if paCanSelfRegister>
                <a id="pa-register-cta" href="${url.registrationUrl}" class="pa-btn-outline">
                  ${msg("paRegisterButton")}
                </a>
              <#else>
                <p id="pa-register-unavailable" class="pa-register-unavailable">
                  ${msg("paRegisterUnavailable")}
                </p>
              </#if>
            </div>
          <#elseif paIsRegisterPage && url?? && url.loginUrl?has_content>
            <div class="pa-footer-switch">
              <span>${msg("paHasAccount")}</span>
              <a id="pa-register-login-link" href="${url.loginUrl}">${msg("doLogIn")}</a>
            </div>
          <#elseif !paIsLoginPage && !paIsResetPage && url?? && url.loginUrl?has_content>
            <div class="pa-footer-switch">
              <a id="pa-return-login-link" href="${url.loginUrl}">${msg("backToLogin")}</a>
            </div>
          </#if>
          <@loginFooter.content/>
        </div>
    </main>
      </div>
    </div>
  </div>
</div>
"""

for old, new, name in ((old_body, new_body, "body/header"), (old_form, new_form, "form"), (old_footer, new_footer, "footer")):
    count = text.count(old)
    if count != 1:
        sys.exit(f"Không tìm thấy duy nhất khối {name} (count={count}); dừng để tránh lệch template.")
    text = text.replace(old, new)

banner = (
    "<#-- POSAdvance login theme v3 (AUTH-THEME-03): dựa trên keycloak.v2/login/template.ftl của Keycloak 26.8.2 "
    "(keycloak-themes-26.8.2.jar, sha1 7c9bbdf9d18d662a9a6d985b3896f7846312ce69). -->\n"
)
dst.parent.mkdir(parents=True, exist_ok=True)
dst.write_text(banner + text, encoding="utf-8")
print(f"Đã sinh {dst}")
