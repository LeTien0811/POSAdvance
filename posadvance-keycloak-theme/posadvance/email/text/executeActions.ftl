<#ftl output_format="plainText">
<#assign requiredActionsText><#if requiredActions??><#list requiredActions><#items as reqActionItem>${msg("requiredAction.${reqActionItem}")}<#sep>, </#sep></#items></#list></#if></#assign>
${msg("paEmailBrandName")} — ${msg("paExecuteActionsHeading")}

<#if user?? && user.firstName?has_content>${msg("paEmailGreetingName", user.firstName)}<#else>${msg("paEmailGreetingGeneric")}</#if>

${msg("paExecuteActionsIntro", msg("paEmailBrandName"))}
<#if requiredActionsText?has_content>
${msg("paExecuteActionsListLabel")} ${requiredActionsText}
</#if>

${link}

${msg("paEmailExpiryNotice", linkExpirationFormatter(linkExpiration))}

${msg("paExecuteActionsIgnore")}

--
${msg("paEmailFooterAuto")}
${msg("paEmailFooterSecurity")}
