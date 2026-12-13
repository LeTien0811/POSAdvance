package com.posadvance.platform.notification.api;

import java.util.Map;
import com.posadvance.platform.notification.api.MailContracts.*;

/**
 * Internal typed contract: source authorizes the business operation and owns
 * recipient/action URL.
 */
public interface MailTemplateApi {
    Pin pin(TemplateKey key, String merchantId, String storeId, String locale);

    Rendered render(Pin pin, TemplateKey key, String merchantId, String storeId, Map<String, String> variables,
            String actionUrl);
}
