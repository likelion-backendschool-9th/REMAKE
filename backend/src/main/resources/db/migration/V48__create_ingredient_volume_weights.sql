-- 재료별 계량 환산표(#610, 결정 #588). 사전 재료마다 "1ml에 몇 g"(grams_per_ml) 하나를 둔다.
-- 레시피의 큰술(15ml)·작은술(5ml)·컵(200ml)을 냉장고의 g으로, g을 ml로 바꿀 때 쓴다. 값이 없는 재료는 지금처럼 바꾸지 않는다.
-- 기준 데이터라 마이그레이션으로만 넣고, 값을 고칠 때도 이 파일을 고치지 않고 새 번호의 마이그레이션을 추가한다. 버전 열은 두지 않는다.
-- 값은 계량스푼에 담아 윗면을 평평하게 깎은 양 기준이다. 숟가락·입자·담는 방법에 따라 10~20% 차이가 나서 바꾼 결과는 근사값이다.
CREATE TABLE ingredient_volume_weights (
    catalog_id   bigint        PRIMARY KEY REFERENCES ingredient_catalog (id),
    grams_per_ml numeric(5, 3) NOT NULL,
    source       varchar(500)  NOT NULL,
    CONSTRAINT ck_ingredient_volume_weights_grams_per_ml CHECK (grams_per_ml > 0)
);

-- 첫 값 2개. 근거 표는 #588 댓글(공개 계량표 평균, 15ml 큰술 기준).
INSERT INTO ingredient_volume_weights (catalog_id, grams_per_ml, source)
SELECT catalog.id, seed.grams_per_ml, seed.source
FROM (VALUES
    ('고춧가루', 0.5, '공개 계량표 평균 1큰술(15ml) 약 7.5g, 평평하게 깎아 담은 계량스푼 기준(#588)'),
    ('다진마늘', 0.8, '공개 계량표 평균 1큰술(15ml) 약 12g, 평평하게 깎아 담은 계량스푼 기준(#588)')
) AS seed (name, grams_per_ml, source)
JOIN ingredient_catalog catalog ON catalog.name = seed.name;
