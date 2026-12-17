package com.posadvance.platform.authorization.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.common.exception.BusinessException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Switch WorkingContext không được tới Store ngoài danh sách actor được thấy. */
class MobileSessionControllerTenantTest {

    private WorkspaceViewController.WorkspaceViews resolved(String storeId) {
        return new WorkspaceViewController.WorkspaceViews(
                "m1", storeId, null, "mem1", "MERCHANT_MANAGER", "MERCHANT",
                true, false, false,
                List.of(new WorkspaceViewController.StoreChoice("s1", "Store 1")),
                List.of(), null, "sub1");
    }

    @Test
    void switchToInvisibleStoreDenied() {
        var views = mock(WorkspaceViewController.class);
        when(views.resolve("s2")).thenReturn(resolved("s2"));
        var controller = new MobileSessionController(views);
        assertThrows(BusinessException.class, () -> controller.switchWorkingContext(
                new MobileSessionController.WorkingContextRequest("m1", "s2", null)));
    }

    @Test
    void switchToVisibleStoreAllowed() {
        var views = mock(WorkspaceViewController.class);
        when(views.resolve("s1")).thenReturn(resolved("s1"));
        var controller = new MobileSessionController(views);
        var me = controller.switchWorkingContext(
                new MobileSessionController.WorkingContextRequest("m1", "s1", null));
        assertEquals("s1", me.storeId());
        assertEquals("s1", me.contextHeaders().get("X-Store-Id"));
    }

    @Test
    void sessionNullStoreIsJsonNullNotString() {
        var views = mock(WorkspaceViewController.class);
        when(views.resolve(null)).thenReturn(resolved(null));
        var controller = new MobileSessionController(views);
        assertNull(controller.session().get("storeId"));
    }
}
