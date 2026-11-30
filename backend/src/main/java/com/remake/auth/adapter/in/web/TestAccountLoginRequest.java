package com.remake.auth.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 테스트 계정 로그인 요청. loginId는 tester01~tester24, passcode는 운영자가 따로 전달한 공용 비밀번호. */
public record TestAccountLoginRequest(
		@NotBlank @Size(max = 20) String loginId,
		@NotBlank @Size(max = 200) String passcode) {
}
