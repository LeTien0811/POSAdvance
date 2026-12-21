package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.order.internal.service.AssistantTaxExportService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AssistantTaxExportControllerTest {
    @Test
    void creationReturnsOnlyOpaqueMetadataAndNeverPublicCache() {
        var exports=mock(AssistantTaxExportService.class);
        var controller=new AssistantTaxExportController(exports);
        var created=new AssistantTaxExportService.Ticket("synthetic-code", Instant.parse("2026-12-21T00:10:00Z"),
                "bang-ke-ban-ra-2026-12.docx", AssistantTaxExportService.Format.DOCX);
        when(exports.create("2026-12", AssistantTaxExportService.Format.DOCX)).thenReturn(created);
        var res=controller.create(new AssistantTaxExportController.Create("2026-12", AssistantTaxExportService.Format.DOCX));
        assertThat(res.getStatusCode().value()).isEqualTo(201);
        assertThat(res.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(res.getBody()).isEqualTo(created);
    }

    @Test
    void binaryDownloadIsPrivateAttachmentForBothDocumentTypes() {
        var exports=mock(AssistantTaxExportService.class);
        var controller=new AssistantTaxExportController(exports);
        for (var format : List.of(AssistantTaxExportService.Format.DOCX, AssistantTaxExportService.Format.XLSX)) {
            var fileName="bang-ke-ban-ra-2026-12."+format.name().toLowerCase(java.util.Locale.ROOT);
            byte[] bytes={1,2,3};
            when(exports.download("synthetic-code")).thenReturn(new AssistantTaxExportService.Download(fileName,format,bytes));
            var res=controller.download("synthetic-code");
            assertThat(res.getStatusCode().value()).isEqualTo(200);
            assertThat(res.getHeaders().getCacheControl()).isEqualTo("no-store");
            assertThat(res.getHeaders().getContentDisposition().getType()).isEqualTo("attachment");
            assertThat(res.getHeaders().getContentDisposition().getFilename()).isEqualTo(fileName);
            assertThat(res.getHeaders().getContentType().toString()).endsWith(
                    format == AssistantTaxExportService.Format.DOCX ? "wordprocessingml.document" : "spreadsheetml.sheet");
            assertThat(res.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(res.getBody()).isEqualTo(bytes);
        }
    }
}
