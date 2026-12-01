INSERT INTO ingredient_catalog (category_id, name, unit, shelf_life_days, is_common_exclusion)
SELECT category.id, seed.name, seed.unit, CAST(seed.shelf_life_days AS integer), seed.is_common_exclusion
FROM (VALUES
    ('VEGETABLE', '모둠쌈', 'G', NULL, false)
) AS seed(category_code, name, unit, shelf_life_days, is_common_exclusion)
JOIN ingredient_categories category ON category.code = seed.category_code;
