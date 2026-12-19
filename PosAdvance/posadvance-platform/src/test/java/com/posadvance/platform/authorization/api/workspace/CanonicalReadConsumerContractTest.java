package com.posadvance.platform.authorization.api.workspace;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.internal.controller.PricingManagementController;
import com.posadvance.platform.price.internal.controller.BasePriceController;
import com.posadvance.platform.price.internal.controller.PriceHistoryController;
import com.posadvance.platform.price.internal.controller.PromotionController;
import com.posadvance.platform.product.internal.web.ProductController;
import com.posadvance.platform.product.internal.web.ProductTemplateController;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Method;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;

class CanonicalReadConsumerContractTest {
    private static boolean permits(Class<?> type, String method, String code) {
        Method m = Arrays.stream(type.getDeclaredMethods()).filter(x -> x.getName().equals(method))
                .findFirst().orElseThrow();
        RequirePermission guard = m.getAnnotation(RequirePermission.class);
        assertNotNull(guard, method);
        return Arrays.asList(guard.action().split(",")).contains(code);
    }

    @Test
    void projectedPriceReadGrantIsRecognizedByCompositeApi() {
        assertTrue(permits(PricingManagementController.class, "getPrices", "PRICING_READ"));
        assertTrue(permits(PricingManagementController.class, "getPriceMatrix", "PRICING_READ"));
        assertTrue(permits(PricingManagementController.class, "getPriceHistory", "PRICING_READ"));
        assertTrue(permits(PriceHistoryController.class, "searchHistory", "PRICING_READ"));
        assertFalse(permits(PricingManagementController.class, "createScheduledPricing", "PRICING_READ"));
        assertFalse(permits(PricingManagementController.class, "getPosProducts", "PRICING_READ"));
    }

    @Test
    void projectedProductReadDoesNotAuthorizeAdoption() {
        assertTrue(permits(ProductTemplateController.class, "list", "PRODUCT_READ"));
        assertTrue(permits(ProductController.class, "listTemplates", "PRODUCT_READ"));
        // Dot 3B Commit 5: endpoint ghi mau cu da go, chi con GET doc
        // tuong thich; adopt chinh thuc o ProductController khong
        // duoc PRODUCT_READ cap quyen ghi.
        assertTrue(Arrays.stream(ProductTemplateController.class.getDeclaredMethods())
                .noneMatch(m -> m.getName().equals("adopt")));
        assertFalse(permits(ProductController.class, "adoptTemplate", "PRODUCT_READ"));
    }
}
