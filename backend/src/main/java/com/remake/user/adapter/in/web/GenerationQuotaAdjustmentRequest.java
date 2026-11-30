package com.remake.user.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** delta는 증가(양수)나 감소(음수)다. reason은 서비스에서 비었는지 확인해 ADMIN_REASON_REQUIRED로 답한다. */
public record GenerationQuotaAdjustmentRequest(@NotNull Integer delta, String reason) { }
