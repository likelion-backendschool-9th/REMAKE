# 지표 SQL (M00–M20)

> 에이전트용 영문: [`docs/agent/metrics-sql.md`](../agent/metrics-sql.md)

[`events.md`](../agent/spec/events.md) Metrics(지표 21개)를 `events` 테이블에서 바로 조회하는 읽기 전용 SQL입니다(이슈 #186 / WBS 8.4).

## 범위

| 포함 | 제외 |
| --- | --- |
| M00–M20 SQL (`events` 직접 조회) | 어드민 API·대시보드 UI (#93, #117) |
| 실제 데이터만 (`is_seed = false`) | 데모 시드 — [`demo-seed.md`](demo-seed.md) (#187) |
| 기간 `[period_from, period_to)` | `event_daily_stats` 테이블 (ERD에서 삭제) |
| 분모 0이면 rate는 `NULL` | 이벤트 이름·계산식 임의 변경 |

계산식과 이벤트 이름은 `events.md`만 따릅니다. 편의상 이름을 바꾸지 마세요.

## 파일

| 경로 | 역할 |
| --- | --- |
| [`backend/sql/metrics/core_metrics_m00_m20.sql`](../../backend/sql/metrics/core_metrics_m00_m20.sql) | 지표마다 SELECT 블록이 있는 단일 파일 |

## 실행 방법

1. 앱 PostgreSQL에 접속합니다(로컬: `backend/docker-compose.yml` + `backend/.env`).
2. `backend/sql/metrics/core_metrics_m00_m20.sql`을 엽니다.
3. 실행할 블록의 `params` CTE에서 `period_from` / `period_to`를 맞춥니다(한국 로컬 시각, 반개구간). M15에는 `as_of`도 있습니다. 확인할 날이 그 날짜보다 이전인 가입만 분모에 넣습니다.
4. **지표 블록을 하나씩** 실행합니다(파일 전체를 한 번에 돌리는 스크립트가 아닙니다).

기간 프리셋(어드민 API 61–63과 같은 의미):

| 프리셋 | `period_from` | `period_to` |
| --- | --- | --- |
| `TODAY` | 오늘 00:00 | 내일 00:00 |
| `LAST_7_DAYS` | 7일 전 00:00 | 오늘 00:00(또는 일 단위로 자른 지금) |
| `LAST_30_DAYS` | 30일 전 00:00 | 오늘 00:00 |

`psql` 예:

```bash
psql "$DATABASE_URL" -f backend/sql/metrics/core_metrics_m00_m20.sql
# 실제로는 params를 고친 뒤 블록 하나만 대화형으로 실행하는 편이 안전합니다.
```

## 지표 목록

| ID | 이름 | 주요 이벤트 | 비고 |
| --- | --- | --- | --- |
| M00 | 소비기한 내 소진율 | E25–E27 | `ROLLUP`으로 전체·카테고리 |
| M01 | 가입 후 24시간 내 온보딩 | E11–E13 | 단계 이탈 보조 쿼리 |
| M02 | 가입 후 24시간 내 첫 재료 | E11, E22 | |
| M03 | OCR 성공률 | E30, E31 | 업무 거절 코드는 별도 집계 |
| M04 | OCR 품목 수정률 | E34, E76 | `(edited+deleted)/ocr_item_count` |
| M05 | 영수증 vs 수동 등록 시간 | E22, E34 | 중앙값·비율 |
| M06 | 임박 알림 → 확인 | E66–E68 | 같은 캘린더일(`occurred_at::date`, KST 로컬 `timestamp`) |
| M07 | 임박 재료 소진율 | E25–E27 | `danger`/`soon` (+ expired 전부) |
| M08 | 레시피 생성 → 요리 | E40, E49 | `recipe_id` 기준 |
| M09 | AI 성공률(종류별) | E40/41, E53/54, E80/81 | 재료 부족: `NO_INGREDIENTS` + `MEAL_PLAN_NO_INGREDIENTS` |
| M10 | 응답 시간 p50/p95 | M09 + OCR | `duration_ms` |
| M11 | 식단표 → 칸 열람 | E53, E58 | 생성 후 7일 이내 |
| M12 | 장바구니 → 냉장고 | E34, E62, E65, E82 | 사용자 삭제는 보조 |
| M13 | 공유 작성 완료율 | E71, E72 | |
| M14 | 공유 저장율·신고율 | E44, E70, E74 | `save_source=shared` |
| M15 | D1·D7·WAU | E01, E11 | 가입일 코호트. 분모는 확인할 날이 `as_of`보다 이전인 가입만. 없으면 rate는 `NULL` |
| M16 | 호출 수·한도 소진 | E07, E30/31, E40/41, E53/54, E75, E80/81 | |
| M17 | 핵심·영수증 퍼널 | E09, E11, E13, E22, E40, E49, E28, E34 | 고유 사용자 |
| M18 | 버린 식재료 금액 | E26 | `has_price=true` 합 |
| M19 | 소비 패턴 이용률 | E35, E38 | |
| M20 | 오류 노출률 | E02, E03 | `error_code` × `screen_name`; 분모는 해당 `screen_name`의 `screen_viewed` |

## 검증 예시

| 확인 | 기대 |
| --- | --- |
| `events`가 비어 있음 | 건수 0, rate 전부 `NULL` |
| 기간 안 행이 모두 `is_seed = true` | 위와 같음(실제 지표에 안 잡힘) |
| 실제 `ingredient_used` 1건 + `ingredient_discarded` 1건 | M00 전체 rate `0.5` |
| 분모 0(예: `shared_recipe_viewed` 없음) | M14 rate `NULL` |
| 탈퇴 회원의 `user_id`가 이벤트에 남음 | 그대로 집계(FK 없음, 설계) |

## SQL 완료와 데이터 축적

이 파일이 끝났다 = **조회 계약**이 맞춰진 것입니다. CLIENT 배치 전송(#332)이나 데모 DB에 시드를 이미 넣었다는 뜻은 아닙니다. 시연용 `is_seed = true` 행은 [`demo-seed.md`](demo-seed.md)(#187)를 따릅니다. 부족한 발행은 해당 이슈에 연결하고, 차트를 채우려고 필터를 약하게 하거나 이벤트 이름을 바꾸지 마세요.

어드민 API 61–63은 같은 계산식을 나중에 쓰면 됩니다. 이 작업은 그 엔드포인트를 만들지 않습니다.
