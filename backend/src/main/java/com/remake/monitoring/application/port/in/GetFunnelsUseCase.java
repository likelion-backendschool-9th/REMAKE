package com.remake.monitoring.application.port.in;

import java.math.BigDecimal;
import java.util.List;

/** 핵심·영수증 퍼널(API 62). 첫 단계의 rateFromPrev는 null이고, 이전 단계 대비 70% 미만이면 dropHigh다. */
public interface GetFunnelsUseCase {

	Funnels getFunnels(String period, boolean excludeSeed);

	record Funnels(List<Step> core, List<Step> receipt) {
	}

	record Step(int step, String eventName, long userCount, BigDecimal rateFromPrev, boolean dropHigh) {
	}
}
