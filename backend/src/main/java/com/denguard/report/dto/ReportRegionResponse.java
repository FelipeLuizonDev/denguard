package com.denguard.report.dto;

import java.util.UUID;

/**
 * Região atribuída à denúncia, como mostrada ao autor.
 */
public record ReportRegionResponse(UUID id, String name) {
}
