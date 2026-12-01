package com.remake.share.adapter.in.web;

import com.remake.share.domain.SharedRecipe;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateSharedRecipeRequest(
		@NotBlank @Size(max = SharedRecipe.TITLE_MAX_LENGTH, message = "공유 제목은 {max}자 이내로 입력해 주세요.")
		@Pattern(regexp = "[^\\x00]*", message = "제목에 사용할 수 없는 문자가 있어요.") String title) {
}
