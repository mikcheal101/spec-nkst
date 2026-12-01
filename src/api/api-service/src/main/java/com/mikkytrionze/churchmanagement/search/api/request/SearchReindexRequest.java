package com.mikkytrionze.churchmanagement.search.api.request;

import java.util.List;

public record SearchReindexRequest(List<String> types, Boolean dryRun) {
}
