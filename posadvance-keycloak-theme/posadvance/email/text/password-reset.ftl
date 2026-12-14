<#ftl output_format="plainText">
${msg("paEmailBrandName")} — ${msg("paPasswordResetHeading")}

<#if user?? && user.firstName?has_content>${msg("paEmailGreetingName", user.firstName)}<#else>${msg("paEmailGreetingGeneric")}</#if>

${msg("paPasswordResetIntro", msg("paEmailBrandName"))}

${link}

${msg("paEmailExpiryNotice", linkExpirationFormatter(linkExpiration))}

${msg("paPasswordResetIgnore")}

--
${msg("paEmailFooterAuto")}
${msg("paEmailFooterSecurity")}
