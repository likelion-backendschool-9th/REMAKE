package com.remake.user.adapter.in.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * delta는 증가(양수)나 감소(음수)이고, 한 번에 -100~100까지만 받는다(운영 화면 기준, 리뷰 반영).
 * 범위를 벗어나면 INVALID_INPUT(400)이다. int 최솟값을 부호 반전해 생기는 overflow도 여기서 막힌다.
 * reason은 서비스에서 비었는지 확인해 ADMIN_REASON_REQUIRED로 답한다.
 */
public record GenerationQuotaAdjustmentRequest(@NotNull @Min(-100) @Max(100) Integer delta, String reason) { }
