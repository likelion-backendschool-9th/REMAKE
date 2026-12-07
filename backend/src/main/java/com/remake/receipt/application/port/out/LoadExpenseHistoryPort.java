package com.remake.receipt.application.port.out;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.receipt.application.port.in.ExpenseHistoryUseCase.Item;

public interface LoadExpenseHistoryPort {

	List<Entry> findBetween(Long userId, LocalDate from, LocalDate to);

	List<Total> findTotals(Long userId, LocalDate from, LocalDate to, YearMonth selected);

	record Total(YearMonth month, LocalDate date, IngredientCategoryCode category, BigInteger amount) {
	}

	record Entry(LocalDate date, Item item) {
	}
}
