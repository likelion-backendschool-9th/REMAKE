package com.remake.auth.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.remake.user.domain.AllergenCode;
import com.remake.user.domain.UserPlan;

/**
 * 1·2차 테스트용 고정 계정 24개. 소셜 로그인 없이 아이디와 공용 비밀번호(서버 설정)로 로그인한다.
 * 처음 로그인할 때 users 행(provider TEST, provider_user_id = 아이디)을 만들고, 요금제·온보딩·냉장고 재료(TestAccountFridgeSeed)를 채운다.
 * <p>
 * 아이디 번호로 그룹을 나눈다(2026-11-29 사용자 결정). 이벤트를 따로 바꾸지 않고 SQL에서 provider_user_id로 나눠 센다.
 * <ul>
 *   <li>tester01~tester10: 개발자 테스터</li>
 *   <li>tester11~tester20: 일반인(외부) 테스터</li>
 *   <li>tester21~tester24: 배포 뒤 서버 확인(스모크)·예비. 지표에서 뺀다</li>
 * </ul>
 * 두 그룹을 공정하게 비교하도록 모든 계정 조건이 같다: PREMIUM, 가구원 2명, 알레르기 없음, 같은 냉장고 재료.
 * 아이디는 레포에 공개되므로 비밀이 아니다. 막는 것은 서버 .env의 비밀번호와 켜고 끄는 설정뿐이다.
 */
public enum TestAccount {
	TESTER01(Group.DEVELOPER),
	TESTER02(Group.DEVELOPER),
	TESTER03(Group.DEVELOPER),
	TESTER04(Group.DEVELOPER),
	TESTER05(Group.DEVELOPER),
	TESTER06(Group.DEVELOPER),
	TESTER07(Group.DEVELOPER),
	TESTER08(Group.DEVELOPER),
	TESTER09(Group.DEVELOPER),
	TESTER10(Group.DEVELOPER),
	TESTER11(Group.GENERAL),
	TESTER12(Group.GENERAL),
	TESTER13(Group.GENERAL),
	TESTER14(Group.GENERAL),
	TESTER15(Group.GENERAL),
	TESTER16(Group.GENERAL),
	TESTER17(Group.GENERAL),
	TESTER18(Group.GENERAL),
	TESTER19(Group.GENERAL),
	TESTER20(Group.GENERAL),
	TESTER21(Group.SPARE),
	TESTER22(Group.SPARE),
	TESTER23(Group.SPARE),
	TESTER24(Group.SPARE);

	/** 테스터 그룹. 지표를 나눠 세는 기준이고 DB에는 저장하지 않는다(아이디 번호로 정해진다). */
	public enum Group {
		DEVELOPER, GENERAL, SPARE
	}

	public static final UserPlan PLAN = UserPlan.PREMIUM;
	public static final int HOUSEHOLD_SIZE = 2;
	public static final List<AllergenCode> ALLERGEN_CODES = List.of();

	private final Group group;

	TestAccount(Group group) {
		this.group = group;
	}

	public static Optional<TestAccount> findByLoginId(String loginId) {
		if (loginId == null) {
			return Optional.empty();
		}
		String normalized = loginId.trim();
		return Arrays.stream(values()).filter(account -> account.loginId().equals(normalized)).findFirst();
	}

	/** tester01 형식. enum 이름을 소문자로 바꾼 값이다. */
	public String loginId() {
		return name().toLowerCase(Locale.ROOT);
	}

	public Group group() {
		return group;
	}
}
