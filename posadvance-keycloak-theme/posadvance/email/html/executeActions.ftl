<#outputformat "plainText">
<#assign requiredActionsText><#if requiredActions??><#list requiredActions><#items as reqActionItem>${msg("requiredAction.${reqActionItem}")}<#sep>, </#sep></#items></#list></#if></#assign>
</#outputformat>

<#import "template.ftl" as layout>
<@layout.emailLayout>
  <h1 style="margin:0 0 16px 0;font-size:20px;font-weight:700;line-height:1.3;color:#171B18;">
    ${msg("paExecuteActionsHeading")}
  </h1>

  <p style="margin:0 0 14px 0;">
    <#if user?? && user.firstName?has_content>
      ${msg("paEmailGreetingName", user.firstName)}
    <#else>
      ${msg("paEmailGreetingGeneric")}
    </#if>
  </p>

  <p style="margin:0 0 14px 0;color:#333D37;">
    ${msg("paExecuteActionsIntro", msg("paEmailBrandName"))}
  </p>

  <#if requiredActionsText?has_content>
    <div style="margin:0 0 20px 0;padding:12px 16px;background-color:#F7F8F6;border:1px solid #E3E7E4;border-radius:8px;font-size:14px;color:#171B18;">
      <strong>${msg("paExecuteActionsListLabel")}</strong> ${requiredActionsText}
    </div>
  </#if>

  <table role="presentation" cellspacing="0" cellpadding="0" border="0" style="margin:24px 0;">
    <tr>
      <td align="center" bgcolor="#456A56" style="border-radius:8px;background-color:#456A56;">
        <a href="${link}" target="_blank" rel="noopener noreferrer"
           style="display:inline-block;padding:13px 26px;font-size:15px;font-weight:600;color:#FFFFFF;text-decoration:none;border-radius:8px;">
          ${msg("paExecuteActionsCta")}
        </a>
      </td>
    </tr>
  </table>

  <p style="margin:0 0 14px 0;font-size:14px;color:#525C56;">
    ${msg("paEmailExpiryNotice", linkExpirationFormatter(linkExpiration))}
  </p>

  <p style="margin:0 0 8px 0;font-size:13px;color:#525C56;">
    ${msg("paEmailFallbackLinkLabel")}
  </p>
  <p style="margin:0 0 18px 0;font-size:12px;line-height:1.5;word-break:break-all;color:#0F766E;">
    <a href="${link}" style="color:#0F766E;text-decoration:underline;">${link}</a>
  </p>

  <p style="margin:0;font-size:13px;color:#525C56;">
    ${msg("paExecuteActionsIgnore")}
  </p>
</@layout.emailLayout>
