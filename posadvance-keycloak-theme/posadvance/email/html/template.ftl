<#-- Bố cục email chuẩn POSAdvance (Minimalist Business):
     - Tương thích Gmail, Outlook, Apple Mail và thiết bị di động (bảng 600px, inline CSS).
     - Không tải font hay JavaScript bên ngoài; không gắn liên kết ảnh nội bộ.
     - Đọc rõ ràng ngay cả khi email client chặn hình ảnh. -->
<#macro emailLayout>
<!DOCTYPE html>
<html lang="${(locale.language)!'vi'}" dir="${(ltr!true)?then('ltr','rtl')}">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <meta name="x-apple-disable-message-reformatting">
  <title>${msg("paEmailBrandName")}</title>
</head>
<body style="margin:0;padding:0;background-color:#F7F8F6;color:#171B18;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'Helvetica Neue',Arial,sans-serif;-webkit-font-smoothing:antialiased;">
  <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="background-color:#F7F8F6;width:100%;">
    <tr>
      <td align="center" style="padding:32px 16px;">
        <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="max-width:600px;width:100%;background-color:#FFFFFF;border:1px solid #E3E7E4;border-radius:12px;">
          <!-- Thanh nhận diện thương hiệu trên cùng -->
          <tr>
            <td style="height:4px;background-color:#456A56;border-radius:12px 12px 0 0;font-size:0;line-height:0;">&nbsp;</td>
          </tr>
          <tr>
            <td style="padding:28px 32px 20px 32px;border-bottom:1px solid #E3E7E4;">
              <#if properties.paEmailLogoUrl?has_content>
                <img src="${properties.paEmailLogoUrl}" alt="${msg("paEmailBrandName")}" width="168" style="display:block;height:auto;border:0;outline:none;text-decoration:none;margin-bottom:6px;">
              <#else>
                <div style="font-size:20px;font-weight:700;letter-spacing:-0.02em;color:#456A56;line-height:1.2;">${msg("paEmailBrandName")}</div>
              </#if>
              <div style="font-size:12px;color:#525C56;margin-top:4px;line-height:1.4;">${msg("paEmailBrandTagline")}</div>
            </td>
          </tr>
          <!-- Nội dung chính -->
          <tr>
            <td style="padding:28px 32px 24px 32px;font-size:15px;line-height:1.65;color:#171B18;">
              <#nested>
            </td>
          </tr>
          <!-- Chân trang -->
          <tr>
            <td style="padding:18px 32px 24px 32px;border-top:1px solid #E3E7E4;background-color:#FAFBF9;border-radius:0 0 12px 12px;font-size:12px;line-height:1.6;color:#525C56;">
              <div>${msg("paEmailFooterAuto")}</div>
              <div style="margin-top:4px;">${msg("paEmailFooterSecurity")}</div>
            </td>
          </tr>
        </table>
      </td>
    </tr>
  </table>
</body>
</html>
</#macro>
