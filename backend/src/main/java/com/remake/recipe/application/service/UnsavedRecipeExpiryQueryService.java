package com.remake.recipe.application.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.recipe.application.port.in.GetUnsavedRecipesExpiringOnUseCase;
import com.remake.recipe.application.port.out.LoadUnsavedRecipeExpiryPort;
import com.remake.recipe.domain.UnsavedRecipeExpiryCount;

import lombok.RequiredArgsConstructor;

/** 저장하지 않은 레시피 만료 집계(#683). 알림 배치가 회원별 건수를 읽을 때 쓴다. */
@Service
@RequiredArgsConstructor
class UnsavedRecipeExpiryQueryService implements GetUnsavedRecipesExpiringOnUseCase {

	private final LoadUnsavedRecipeExpiryPort loadUnsavedRecipeExpiryPort;

	@Override
	@Transactional(readOnly = true)
	public List<UnsavedRecipeExpiryCount> getCountsExpiringOn(LocalDate expiryDateKst) {
		Objects.requireNonNull(expiryDateKst, "expiryDateKst");
		return loadUnsavedRecipeExpiryPort.findCountsExpiringOn(expiryDateKst);
	}
}
