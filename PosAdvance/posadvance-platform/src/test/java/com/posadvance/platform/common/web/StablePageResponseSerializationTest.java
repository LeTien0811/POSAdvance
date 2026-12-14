package com.posadvance.platform.common.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.dto.PageResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Kiểm thử hồi quy serialization phân trang (BUG-005):
 * bảo đảm PageImpl được chuyển sang PageResponse phẳng trước khi Jackson serialize,
 * giữ nguyên contract JSON của toàn bộ Frontend consumer và loại bỏ trường nội bộ Spring Pageable.
 */
class StablePageResponseSerializationTest {

    record SampleItem(String id, String name) {}

    @RestController
    static class SamplePagedController {
        @GetMapping("/test/direct-page")
        Page<SampleItem> directPage() {
            var pageable = PageRequest.of(1, 2, Sort.by("name").ascending());
            return new PageImpl<>(List.of(new SampleItem("3", "Item C"), new SampleItem("4", "Item D")), pageable, 5);
        }

        @GetMapping("/test/wrapped-page")
        ApiResponse<Page<SampleItem>> wrappedPage() {
            var pageable = PageRequest.of(0, 10);
            Page<SampleItem> page = new PageImpl<>(List.of(new SampleItem("1", "Item A")), pageable, 1);
            return ApiResponse.ok(page, "Loaded");
        }

        @GetMapping("/test/empty-page")
        Page<SampleItem> emptyPage() {
            return Page.empty(PageRequest.of(0, 20));
        }

        @GetMapping("/test/plain")
        ApiResponse<SampleItem> plain() {
            return ApiResponse.ok(new SampleItem("9", "Plain"), "OK");
        }
    }

    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new SamplePagedController())
            .setControllerAdvice(new StablePageResponseAdvice())
            .build();

    @Test
    void directPagePreservesFlatContractWithoutSpringInternalFields() throws Exception {
        mockMvc.perform(get("/test/direct-page"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].id").value("3"))
                .andExpect(jsonPath("$.content[1].name").value("Item D"))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.numberOfElements").value(2))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.empty").value(false))
                .andExpect(jsonPath("$.pageable").doesNotExist())
                .andExpect(jsonPath("$.sort").doesNotExist())
                .andExpect(jsonPath("$.page").doesNotExist());
    }

    @Test
    void apiResponseWrappedPagePreservesEnvelopeAndFlatDataContract() throws Exception {
        mockMvc.perform(get("/test/wrapped-page"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Loaded"))
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("1"))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.totalPages").value(1))
                .andExpect(jsonPath("$.data.number").value(0))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.first").value(true))
                .andExpect(jsonPath("$.data.last").value(true))
                .andExpect(jsonPath("$.data.empty").value(false))
                .andExpect(jsonPath("$.data.pageable").doesNotExist())
                .andExpect(jsonPath("$.data.page").doesNotExist());
    }

    @Test
    void emptyPageSerializesDeterministically() throws Exception {
        mockMvc.perform(get("/test/empty-page"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.numberOfElements").value(0))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.empty").value(true));
    }

    @Test
    void adviceDoesNotMutateOriginalApiResponseAndPassesNonPageBodiesUntouched() {
        var advice = new StablePageResponseAdvice();
        Page<SampleItem> page = new PageImpl<>(List.of(new SampleItem("1", "A")), PageRequest.of(0, 10), 1);
        ApiResponse<Page<SampleItem>> original = ApiResponse.ok(page, "Original");

        Object transformed = advice.beforeBodyWrite(original, null, null, null, null, null);
        ApiResponse<?> wrapped = assertInstanceOf(ApiResponse.class, transformed);
        assertInstanceOf(PageResponse.class, wrapped.getData());
        assertSame(page, original.getData());

        ApiResponse<String> plain = ApiResponse.ok("ok");
        assertSame(plain, advice.beforeBodyWrite(plain, null, null, null, null, null));

        PageResponse<Object> nullSafe = PageResponse.from(null);
        assertTrue(nullSafe.empty());
        assertEquals(0L, nullSafe.totalElements());
        assertFalse(PageResponse.from(page).empty());
    }
}
