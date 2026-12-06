package com.remake.receipt.adapter.out.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.receipt.application.port.in.ExpenseHistoryUseCase.Item;
import com.remake.receipt.application.port.in.UpdateManualIngredientExpenseUseCase.Command;
import com.remake.receipt.application.port.out.LoadExpenseHistoryPort;
import com.remake.receipt.application.port.out.ManualIngredientExpensePort;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class ExpenseHistoryPersistenceAdapter implements LoadExpenseHistoryPort, ManualIngredientExpensePort {

	private static final String EXPENSE_ENTRIES = """
				    SELECT r.purchased_on, i.category_id, i.name, i.storage, i.amount, i.unit, i.price,
				           0 AS source_order, i.id AS item_id
				      FROM receipts r JOIN receipt_items i ON i.receipt_id = r.id
				     WHERE r.user_id = :userId AND r.purchased_on >= :from AND r.purchased_on < :to
				       AND i.price IS NOT NULL
				    UNION ALL
				    SELECT CAST(m.created_at AS date) AS purchased_on, m.category_id, m.name, m.storage, m.amount, m.unit, m.price,
				           1 AS source_order, m.ingredient_id AS item_id
				      FROM manual_ingredient_expenses m
				     WHERE m.user_id = :userId AND m.created_at >= :fromTime AND m.created_at < :toTime
					       AND m.price IS NOT NULL
				""";

	private final JdbcClient jdbc;

	@Override
	public List<Entry> findBetween(Long userId, LocalDate from, LocalDate to) {
		return jdbc.sql("""
				SELECT e.purchased_on, e.name, c.code, c.image_url, e.storage, e.amount, e.unit, e.price
				  FROM (
				%s
				  ) e JOIN ingredient_categories c ON c.id = e.category_id
				 ORDER BY e.purchased_on, e.source_order, e.item_id
				""".formatted(EXPENSE_ENTRIES))
				.param("userId", userId)
				.param("from", from)
				.param("to", to)
				.param("fromTime", from.atStartOfDay())
				.param("toTime", to.atStartOfDay())
				.query((rs, rowNum) -> new Entry(rs.getObject("purchased_on", LocalDate.class),
						new Item(rs.getString("name"), IngredientCategoryCode.valueOf(rs.getString("code")),
								rs.getString("image_url"), StorageLocation.valueOf(rs.getString("storage")),
								rs.getBigDecimal("amount"), IngredientUnit.valueOf(rs.getString("unit")), rs.getLong("price"))))
				.list();
	}

	@Override
	public List<Total> findTotals(Long userId, LocalDate from, LocalDate to, YearMonth selected) {
		return jdbc.sql("""
				WITH buckets AS (
				    SELECT CAST(date_trunc('month', e.purchased_on) AS date) AS month,
				           CASE WHEN e.purchased_on >= :selectedFrom AND e.purchased_on < :selectedTo
				                THEN e.purchased_on END AS day,
				           CASE WHEN e.purchased_on >= :selectedFrom AND e.purchased_on < :selectedTo
				                THEN e.category_id END AS category_id,
				           e.price
				      FROM (%s) e
				)
				SELECT b.month, b.day, c.code, SUM(b.price) AS total
				  FROM buckets b LEFT JOIN ingredient_categories c ON c.id = b.category_id
				 GROUP BY b.month, b.day, c.code
				""".formatted(EXPENSE_ENTRIES))
				.param("userId", userId)
				.param("from", from)
				.param("to", to)
				.param("fromTime", from.atStartOfDay())
				.param("toTime", to.atStartOfDay())
				.param("selectedFrom", selected.atDay(1))
				.param("selectedTo", selected.plusMonths(1).atDay(1))
				.query((rs, rowNum) -> {
					var code = rs.getString("code");
					return new Total(YearMonth.from(rs.getObject("month", LocalDate.class)),
							rs.getObject("day", LocalDate.class),
							code == null ? null : IngredientCategoryCode.valueOf(code),
							rs.getBigDecimal("total").toBigIntegerExact());
				})
				.list();
	}

	@Override
	public void save(Ingredient ingredient, LocalDateTime registeredAt) {
		jdbc.sql("""
				INSERT INTO manual_ingredient_expenses
				    (ingredient_id, user_id, category_id, name, storage, amount, unit, price, created_at)
				VALUES (:id, :userId, :categoryId, :name, :storage, :amount, :unit, :price, :createdAt)
				""")
				.param("id", ingredient.id())
				.param("userId", ingredient.userId())
				.param("categoryId", ingredient.categoryId())
				.param("name", ingredient.name())
				.param("storage", ingredient.storage().name())
				.param("amount", ingredient.initialAmount())
				.param("unit", ingredient.unit().name())
				.param("price", ingredient.price())
				.param("createdAt", registeredAt)
				.update();
	}

	@Override
	public void update(Command command) {
		jdbc.sql("""
				UPDATE manual_ingredient_expenses
				   SET name = COALESCE(:name, name),
				       category_id = COALESCE(:categoryId, category_id),
				       storage = COALESCE(:storage, storage),
				       amount = COALESCE(:amount, amount),
				       unit = COALESCE(:unit, unit),
				       price = CASE WHEN :priceChanged THEN :price ELSE price END
				 WHERE ingredient_id = :ingredientId
				""")
				.param("name", command.name())
				.param("categoryId", command.categoryId())
				.param("storage", command.storage() == null ? null : command.storage().name())
				.param("amount", command.amount())
				.param("unit", command.unit() == null ? null : command.unit().name())
				.param("priceChanged", command.priceChanged())
				.param("price", command.price())
				.param("ingredientId", command.ingredientId())
				.update();
	}

	@Override
	public void deleteAllForUser(Long userId) {
		jdbc.sql("DELETE FROM manual_ingredient_expenses WHERE user_id = :userId")
				.param("userId", userId)
				.update();
	}
}
