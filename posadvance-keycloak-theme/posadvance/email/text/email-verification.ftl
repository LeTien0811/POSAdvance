<#ftl output_format="plainText">
${msg("paEmailBrandName")} — ${msg("paEmailVerifyHeading")}

<#if user?? && user.firstName?has_content>${msg("paEmailGreetingName", user.firstName)}<#else>${msg("paEmailGreetingGeneric")}</#if>

${msg("paEmailVerifyIntro", msg("paEmailBrandName"))}

${link}

${msg("paEmailExpiryNotice", linkExpirationFormatter(linkExpiration))}

${msg("paEmailVerifyIgnore")}

--
${msg("paEmailFooterAuto")}
${msg("paEmailFooterSecurity")}
