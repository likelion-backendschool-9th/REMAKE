package com.remake.share.domain;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/** 작성자 정보는 원본 recipeId로만 연결하며 외부 응답에는 포함하지 않는다. */
public record SharedRecipe(Long id, Long recipeId, String title, String imageKey, Status status,
		LocalDateTime createdAt, LocalDateTime editedAt) {
	/** 기존 레시피 제목과 같은 상한. FE 입력도 같은 길이로 제한한다. */
	public static final int TITLE_MAX_LENGTH = 100;

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	public enum Status { VISIBLE, HIDDEN, DELETED }

	/** 수정 전 URL은 유지하고 수정 후에는 사진 키의 임의 파일명으로 캐시 버전을 구분한다. */
	public static String imageUrl(Long id, String imageKey, LocalDateTime editedAt) {
		String url = "/api/v1/user/shared-recipe-photos/" + id;
		return editedAt == null ? url : url + "?v=" + photoVersion(imageKey);
	}

	public static String photoVersion(String imageKey) {
		return imageKey.substring(imageKey.lastIndexOf('/') + 1);
	}

	/** 같은 원본의 공개/숨김 글은 KST 월요일 0시 시작 주 안에 하나만 허용한다. 삭제 후 재공유는 가능하다(#564). 게시(51)와 상세의 shareable(30)이 같이 쓴다. */
	public static LocalDateTime weekStart(Clock clock) {
		return LocalDate.now(clock.withZone(KST))
				.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay();
	}
}
