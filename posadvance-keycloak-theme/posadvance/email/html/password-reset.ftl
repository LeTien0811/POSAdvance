<#import "template.ftl" as layout>
<@layout.emailLayout>
  <h1 style="margin:0 0 16px 0;font-size:20px;font-weight:700;line-height:1.3;color:#171B18;">
    ${msg("paPasswordResetHeading")}
  </h1>

  <p style="margin:0 0 14px 0;">
    <#if user?? && user.firstName?has_content>
      ${msg("paEmailGreetingName", user.firstName)}
    <#else>
      ${msg("paEmailGreetingGeneric")}
    </#if>
  </p>

  <p style="margin:0 0 20px 0;color:#333D37;">
    ${msg("paPasswordResetIntro", msg("paEmailBrandName"))}
  </p>

  <table role="presentation" cellspacing="0" cellpadding="0" border="0" style="margin:24px 0;">
    <tr>
      <td align="center" bgcolor="#456A56" style="border-radius:8px;background-color:#456A56;">
        <a href="${link}" target="_blank" rel="noopener noreferrer"
           style="display:inline-block;padding:13px 26px;font-size:15px;font-weight:600;color:#FFFFFF;text-decoration:none;border-radius:8px;">
          ${msg("paPasswordResetCta")}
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
    ${msg("paPasswordResetIgnore")}
  </p>
</@layout.emailLayout>
