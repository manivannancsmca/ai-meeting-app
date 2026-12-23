package com.nibe.meeting.common;

import java.util.List;

public record PageResponse<T>(List<T> items, int page, int totalPages, long totalItems) {
}
