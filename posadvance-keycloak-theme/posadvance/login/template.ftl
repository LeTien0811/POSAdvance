<#-- POSAdvance login theme v3 (AUTH-THEME-03): dựa trên keycloak.v2/login/template.ftl của Keycloak 26.8.2 (keycloak-themes-26.8.2.jar, sha1 7c9bbdf9d18d662a9a6d985b3896f7846312ce69). -->
<#import "field.ftl" as field>
<#import "footer.ftl" as loginFooter>
<#import "theme-resources.ftl" as themeResourceTags>
<#macro username>
  <#assign label>
    <#if !realm.loginWithEmailAllowed>${msg("username")}<#elseif !realm.registrationEmailAsUsername>${msg("usernameOrEmail")}<#else>${msg("email")}</#if>
  </#assign>
  <@field.group name="username" label=label>
    <div class="${properties.kcInputGroup}">
      <div class="${properties.kcInputGroupItemClass} ${properties.kcFill}">
        <span class="${properties.kcInputClass} ${properties.kcFormReadOnlyClass}">
          <input id="kc-attempted-username" value="${auth.attemptedUsername}" readonly>
        </span>
      </div>
      <div class="${properties.kcInputGroupItemClass}">
        <button id="reset-login" class="${properties.kcFormPasswordVisibilityButtonClass} kc-login-tooltip" type="button" 
              aria-label="${msg('restartLoginTooltip')}" onclick="location.href='${url.loginRestartFlowUrl}'">
            <i class="fa-sync-alt fas" aria-hidden="true"></i>
            <span class="kc-tooltip-text">${msg("restartLoginTooltip")}</span>
        </button>
      </div>
    </div>
  </@field.group>
</#macro>

<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<!DOCTYPE html>
<html class="${properties.kcHtmlClass!}" lang="${lang}"<#if realm.internationalizationEnabled> dir="${(locale.rtl)?then('rtl','ltr')}"</#if>>

<head>
    <meta charset="utf-8">
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
    <meta name="color-scheme" content="light${darkMode?then(' dark', '')}">
    <meta name="viewport" content="width=device-width, initial-scale=1">

    <#if properties.meta?has_content>
        <#list properties.meta?split(' ') as meta>
            <meta name="${meta?split('==')[0]}" content="${meta?split('==')[1]}"/>
        </#list>
    </#if>
    <title>${title!}</title>
    <#if themeResources?? && themeResources.favicons?has_content>
        <@themeResourceTags.renderFavicons themeResources.favicons url.resourcesPath />
    <#else>
        <link rel="icon" href="${url.resourcesPath}/img/favicon.ico" />
    </#if>
    <#if themeResources?? && themeResources.stylesCommon?has_content>
        <@themeResourceTags.renderStyles themeResources.stylesCommon url.resourcesCommonPath />
    <#elseif properties.stylesCommon?has_content>
        <#list properties.stylesCommon?split(' ') as style>
            <link href="${url.resourcesCommonPath}/${style}" rel="stylesheet" />
        </#list>
    </#if>
    <#if themeResources?? && themeResources.styles?has_content>
        <@themeResourceTags.renderStyles themeResources.styles url.resourcesPath />
    <#elseif properties.styles?has_content>
        <#list properties.styles?split(' ') as style>
            <link href="${url.resourcesPath}/${style}" rel="stylesheet" />
        </#list>
    </#if>
    <script type="importmap">
        {
            "imports": {
                "rfc4648": "${url.resourcesCommonPath}/vendor/rfc4648/rfc4648.js"
            }
        }
    </script>
    <#if darkMode>
      <script type="module" async blocking="render">
          <#outputformat "JavaScript">
          const DARK_MODE_CLASS = ${properties.kcDarkModeClass?c};
          const mediaQuery = window.matchMedia("(prefers-color-scheme: dark)");

          updateDarkMode(mediaQuery.matches);
          mediaQuery.addEventListener("change", (event) => updateDarkMode(event.matches));

          function updateDarkMode(isEnabled) {
            const { classList } = document.documentElement;

            if (isEnabled) {
              classList.add(DARK_MODE_CLASS);
            } else {
              classList.remove(DARK_MODE_CLASS);
            }
          }
          </#outputformat>
      </script>
    </#if>
    <#if themeResources?? && themeResources.scripts?has_content>
        <@themeResourceTags.renderScripts themeResources.scripts url.resourcesPath "text/javascript" />
    <#elseif properties.scripts?has_content>
        <#list properties.scripts?split(' ') as script>
            <script src="${url.resourcesPath}/${script}" type="text/javascript"></script>
        </#list>
    </#if>
    <#if scripts??>
        <#list scripts as script>
            <script src="${script}" type="text/javascript"></script>
        </#list>
    </#if>
    <script type="module" src="${url.resourcesPath}/js/passwordVisibility.js"></script>
    <script type="module">
        <#outputformat "JavaScript">
        import { startSessionPolling } from ${(url.resourcesPath + "/js/authChecker.js")?c};

        startSessionPolling(
            ${url.ssoLoginInOtherTabsUrl?c}
        );
        </#outputformat>
    </script>
    <script type="module">
        document.addEventListener("click", (event) => {
            const link = event.target.closest("a[data-once-link]");

            if (!link) {
                return;
            }

            if (link.getAttribute("aria-disabled") === "true") {
                event.preventDefault();
                return;
            }

            const { disabledClass } = link.dataset;

            if (disabledClass) {
                link.classList.add(...disabledClass.trim().split(/\s+/));
            }

            link.setAttribute("role", "link");
            link.setAttribute("aria-disabled", "true");
        });
    </script>
    <#if authenticationSession??>
        <script type="module">
             <#outputformat "JavaScript">
            import { checkAuthSession } from ${(url.resourcesPath + "/js/authChecker.js")?c};

            checkAuthSession(
                ${authenticationSession.authSessionIdHash?c}
            );
            </#outputformat>
        </script>
    </#if>
    <script>
      // Workaround for https://bugzilla.mozilla.org/show_bug.cgi?id=1404468
      const isFirefox = true;
    </script>
</head>

<#-- POSAdvance AUTH-THEME-03 (v3): xác định Home URL đáng tin cậy theo allowlist cố định, chống open redirect. -->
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
    <main class="${properties.kcLoginMain!}">
      <div class="${properties.kcLoginMainHeader!}">
        <h1 class="${properties.kcLoginMainTitle!}" id="kc-page-title"><#nested "header"></h1>
        <#if realm.internationalizationEnabled  && locale.supported?size gt 1>
        <div class="${properties.kcLoginMainHeaderUtilities!}">
          <div class="${properties.kcInputClass!}">
            <select
              aria-label="${msg("languages")}"
              id="login-select-toggle"
              onchange="if (this.value) window.location.href=this.value"
            >
              <#list locale.supported?sort_by("label") as l>
                <option
                  value="${l.url}"
                  ${(l.languageTag == locale.currentLanguageTag)?then('selected','')}
                >
                  ${l.label}
                </option>
              </#list>
            </select>
            <span class="${properties.kcFormControlUtilClass}">
              <span class="${properties.kcFormControlToggleIcon!}">
                <svg
                  class="pf-v5-svg"
                  viewBox="0 0 320 512"
                  fill="currentColor"
                  aria-hidden="true"
                  role="img"
                  width="1em"
                  height="1em"
                >
                  <path
                    d="M31.3 192h257.3c17.8 0 26.7 21.5 14.1 34.1L174.1 354.8c-7.8 7.8-20.5 7.8-28.3 0L17.2 226.1C4.6 213.5 13.5 192 31.3 192z"
                  >
                  </path>
                </svg>
              </span>
            </span>
          </div>
        </div>
        </#if>
      </div>
      <div class="${properties.kcLoginMainBody!}">
        <#if !(auth?has_content && auth.showUsername() && !auth.showResetCredentials())>
            <#if displayRequiredFields>
                <div class="${properties.kcContentWrapperClass!}">
                    <div class="${properties.kcLabelWrapperClass!} subtitle">
                        <span class="${properties.kcInputHelperTextItemTextClass!}">
                          <span class="${properties.kcInputRequiredClass!}">*</span> ${msg("requiredFields")}
                        </span>
                    </div>
                </div>
            </#if>
        <#else>
            <#if displayRequiredFields>
                <div class="${properties.kcContentWrapperClass!}">
                    <div class="${properties.kcLabelWrapperClass!} subtitle">
                        <span class="${properties.kcInputHelperTextItemTextClass!}">
                          <span class="${properties.kcInputRequiredClass!}">*</span> ${msg("requiredFields")}
                        </span>
                    </div>
                    <div class="${properties.kcFormClass} ${properties.kcContentWrapperClass}">
                        <#nested "show-username">
                        <@username />
                    </div>
                </div>
            <#else>
                <div class="${properties.kcFormClass} ${properties.kcContentWrapperClass}">
                  <#nested "show-username">
                  <@username />
                </div>
            </#if>
        </#if>

        <#-- App-initiated actions should not see warning messages about the need to complete the action -->
        <#-- during login.                                                                               -->
        <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
            <div class="${properties.kcAlertClass!} pf-m-${(message.type = 'error')?then('danger', message.type)}">
                <div class="${properties.kcAlertIconClass!}">
                    <#if message.type = 'success'><span class="${properties.kcFeedbackSuccessIcon!}"></span></#if>
                    <#if message.type = 'warning'><span class="${properties.kcFeedbackWarningIcon!}"></span></#if>
                    <#if message.type = 'error'><span class="${properties.kcFeedbackErrorIcon!}"></span></#if>
                    <#if message.type = 'info'><span class="${properties.kcFeedbackInfoIcon!}"></span></#if>
                </div>
                <span class="${properties.kcAlertTitleClass!} kc-feedback-text">${message.summary}</span>
            </div>
        </#if>

        <#-- POSAdvance: hiển thị chính sách mật khẩu hiện hành của Realm (chỉ đọc, không thay đổi policy). -->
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

        <#if auth?has_content && auth.showTryAnotherWayLink()>
          <form id="kc-select-try-another-way-form" action="${url.loginAction}" method="post" novalidate="novalidate">
              <input type="hidden" name="tryAnotherWay" value="on"/>
              <a id="try-another-way" href="javascript:document.forms['kc-select-try-another-way-form'].requestSubmit()"
                  class="${properties.kcButtonSecondaryClass} ${properties.kcButtonBlockClass} ${properties.kcMarginTopClass}">
                    ${msg("doTryAnotherWay")}
              </a>
          </form>
        </#if>

        <#if switchOrganizationEnabled?? && switchOrganizationEnabled>
          <form id="kc-switch-organization-form" action="${url.loginAction}" method="post" novalidate="novalidate">
              <input type="hidden" name="switchOrganization" value="true"/>
              <a id="switch-organization" href="javascript:document.forms['kc-switch-organization-form'].requestSubmit()"
                  class="${properties.kcButtonSecondaryClass} ${properties.kcButtonBlockClass} ${properties.kcMarginTopClass}">
                    ${msg("doSwitchOrganization")}
              </a>
          </form>
        </#if>

          <div class="${properties.kcLoginMainFooter!}">
              <#nested "socialProviders">

              <#if displayInfo>
                  <div id="kc-info" class="${properties.kcLoginMainFooterBand!} ${properties.kcFormClass}">
                      <div id="kc-info-wrapper" class="${properties.kcLoginMainFooterBandItem!}">
                          <#nested "info">
                      </div>
                  </div>
              </#if>
          </div>
      </div>

        <div class="${properties.kcLoginMainFooter!} pa-card-footer">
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
</body>
</html>
</#macro>
