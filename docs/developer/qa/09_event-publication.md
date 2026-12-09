# 이벤트 발행·적재 점검 (#196)

WBS 10.6 / [#196](https://github.com/likelion-backendschool-9th/REMAKE/issues/196). 정의서 80개 이벤트가 **실제로 한 번만** 쌓이는지 추적하는 QA 기록입니다. 계약 이름 정합은 `#172`·`EventContractTest`가 담당하고, 이 문서는 **발행 지점·누락**을 봅니다.

조사 기준: `dev` (2026-12-04), `EventName` 80개(CLIENT 45 · SERVER 35). 처음 조사는 2026-11-30이고, 12/4에 CLIENT `track()` 호출을 코드에서 다시 셌습니다(`app/_lib/events/catalog.ts`의 45개 이름마다 `track("이름"` 호출 검색).

## 요약

| 구분 | 상태 |
| --- | --- |
| 계약(이름·주체·허용 속성) | 통과 (`EventContractTest`) |
| SERVER 발행 지점(main `EventName` 참조) | **35/35 있음** (`EventEmissionSiteTest`) |
| CLIENT `track()` 호출 | **43/45** (보내지 않기로 한 1개, 남은 1개는 #169) |
| 공통 전송 | `#332` / PR #387 — `POST /api/v1/user/events`, 401이 로그인 풀림으로 이어지지 않음 |
| 속성 소문자·storage 대문자 | `#172` 반영. 기존 대문자 행은 Flyway `V30` |
| 화면 코드 | `Screen` 41개(+UNKNOWN) |

## SERVER (35) — 발행 지점 있음

모두 `backend/src/main/java`에서 `EventName.*` 참조가 있습니다. 대표 경로:

| 영역 | 이벤트 | 비고 |
| --- | --- | --- |
| 인증 | E09~E11, E13, E17~E18 | OAuth·온보딩·탈퇴 |
| 구독 | E84~E89 | 시작·실패·갱신·해지·종료·환불. E86은 자동결제 Job(#168, `SubscriptionService`) |
| 냉장고 | E22, E25~E27 | 추가·사용·폐기·만료 Job |
| 영수증 | E30·E31·E34 | OCR·저장 |
| 레시피 | E07(일부), E40·E41, E44, E49 | 생성·실패·저장·요리완료 |
| 식단 | E07(일부), E53·E54, E79~E81 | Job 완료·칸 삭제·교체 |
| 장바구니 | E62·E82 | `AddCartItemsUseCase`·냉장고 이동 |
| 알림 | E66 | 임박·식단 완료/실패 포함 |
| 공유·보상 | E72·E74·E75 | 게시·신고·주간 보상 Job |

수동 적재 확인(방법 V)은 영역 QA 표의 이벤트 행을 따른다. 이 표는 “호출 코드가 있다”까지만 보장한다.

## CLIENT (45) — `track()` 연결 현황

### 연결됨 (43)

`app_opened`, `screen_viewed`, `error_shown`, `login_started`, `onboarding_step_completed`, `setting_changed`, `excluded_ingredients_updated`, `logout_confirmed`, `fridge_list_viewed`, `fridge_filter_applied`, `ingredient_add_started`, `ingredient_edited`, `ingredient_deleted`, `receipt_scan_started`, `receipt_item_edited`, `receipt_item_added_manually`, `receipt_result_abandoned`, `receipt_list_viewed`, `receipt_detail_viewed`, `receipt_deleted`, `consumption_pattern_viewed`, `recipe_generate_started`, `recipe_regenerated`, `recipe_detail_viewed`, `recipe_unsaved`, `recipe_favorited`, `recipe_saved_list_viewed`, `step_play_started`, `cook_deduct_viewed`, `cook_feedback_answered`, `meal_plan_setup_viewed`, `meal_plan_generate_started`, `meal_calendar_viewed`, `meal_day_viewed`, `meal_slot_opened`, `meal_plan_overlap_answered`, `cart_viewed`, `cart_items_deleted`, `notification_banner_clicked`, `notification_list_viewed`, `ranking_viewed`, `shared_recipe_viewed`, `shared_write_started`

`cook_feedback_answered`(E50)는 요리 차감 뒤 냉장고 추천 시트(PR #524, 12/4 머지)에서 보냅니다. 장바구니 `cart_items_deleted`는 삭제 모드와 레시피별 줄 삭제(`deleted_count: 1`)에서 보냅니다. PR #573이 병합되면 레시피별 줄은 냉장고 이동(#559)이라 보내지 않습니다.

### 보내지 않기로 함 (1)

계약에는 남지만 화면에서 보낼 곳이 없어진 이벤트입니다. `track(...)`을 붙이지 않습니다.

| 이벤트 | 이유 |
| --- | --- |
| `cart_amount_changed` (E64) | #513부터 장바구니 화면에 수량 변경이 없어 보내지 않음(`events.md` "stops sending") |

### 아직 화면에서 안 보냄 (1)

기능 담당이 해당 화면 연동 PR에서 `track(...)`을 붙인다. QA(#196)가 대신 구현하지 않는다.

| 이벤트 | 담당 이슈 | 비고 |
| --- | --- | --- |
| `subscription_checkout_started` (E83) | #169 (담당 미정) | 카드 등록 창을 여는 곳에 `TODO(#169)`로 남아 있음(`SubscriptionContainer`) |

## 중복·전송·시드

| 항목 | 상태 |
| --- | --- |
| SERVER/CLIENT 이중 기록 | 규칙은 “한 행동 한 쪽”. 결과성(OCR·AI·저장·차감)은 SERVER만. 화면 조회·시작은 CLIENT |
| 새로고침 시 CLIENT 이중 전송 | PR #397에서 keepalive 큐 처리 수정(리뷰 중이면 배포 전 확인) |
| `is_seed` | 데모 시드만 true. 지표는 `is_seed = false` |
| 보관 180일 | 정기 삭제 Job 있음 |
| 전송 실패 | `createApiTransport`가 화면을 막지 않음(keep/drop) |

## 1차 사용성 테스트 적재 점검 (12/2)

[`usability_test_event_check.sql`](../../../backend/sql/metrics/usability_test_event_check.sql) V1~V6을 운영 DB에서 읽기 전용으로 돌린 결과입니다(tester01~20, 12/2 18:30까지, `is_seed = false`, 김재연 님이 실행). 자세한 표는 #196 댓글에 있습니다.

| 항목 | 결과 | 판단 |
| --- | --- | --- |
| V1 P0 이벤트 적재 | 37개 중 32개 적재, 0건 5개 | `login_started`·`onboarding_step_completed`(테스트 계정은 `/test` 로그인), `login_failed`·`ingredient_expired`(실패·만료가 없었음)는 정상. `cook_feedback_answered`는 시트가 없어서였고 PR #524로 붙임 |
| V2 중복 | `meal_day_viewed` 같은 초 24건, `app_opened` 같은 초 2건 | 코드상 한 번 고를 때 한 번만 보냄. 속성에 날짜가 없어 다른 날을 1초 안에 연달아 누르면 같은 행으로 잡힘. 코드는 고치지 않고 2차에서 다시 봄. `app_opened`는 탭을 두 개 연 경우로 봄 |
| V2 그 밖의 2초 안 중복 | `ingredient_added`·`ingredient_used` 등 | 여러 재료를 한 번에 등록·차감해 ms 간격으로 쌓인 것. 정상 |
| V4 공통 필드 | CLIENT 40종 모두 `session_id`·`platform`·`app_version` 있음 | 정상. `screen` 빈 값은 앱 열기·비동기 작업·알림뿐(정의대로) |
| V5 개인정보·형식 | 속성 키에 `@`·한글, 중첩 값, 키 25개 초과 0건 | 통과 |
| V6 적재 지연 | CLIENT 중앙값 14.7초·p95 30.2초, SERVER 0초 | 배치 주기와 맞음. CLIENT 음수 75건(2%)은 기기 시계 차이라 시간 계산은 SERVER 이벤트 기준 |

## 할 일 (#196)

- [x] SERVER 발행 지점 전수(코드 참조) + 회귀 테스트
- [x] CLIENT 연결/미연결 목록 작성
- [x] 미연결 CLIENT를 영역 PR에 붙였는지 재확인 → 43/45(12/4). 남은 E83은 #169
- [x] P0 경로 events 1회 적재·중복 없음 확인: 1차 사용성 테스트(12/2) V1·V2
- [ ] 2차 사용성 테스트(12/7) 뒤 같은 SQL로 다시 확인: `cook_feedback_answered`가 쌓이는지(#524 배포 뒤), `meal_day_viewed`·`app_opened` 같은 초 중복 비율, `cart_items_deleted`(E65, 1차 0건)를 한 번 눌러 쌓이는지
- [ ] 구독 Job·주간 보상·장바구니 세 경로 적재 확인: 사용성 테스트에서 쓰지 않는 기능이라 테스트 데이터로는 확인되지 않음. 발행 코드는 있음(`EventEmissionSiteTest`)
- [x] 개인정보 필터·공통 필드 스모크: 1차 V4·V5 통과

## 참고

- 사용성 테스트 데이터로 적재 확인: [`backend/sql/metrics/usability_test_event_check.sql`](../../../backend/sql/metrics/usability_test_event_check.sql)(V1~V6, 읽는 법은 [`metrics-sql.md`](../metrics-sql.md#사용성-테스트-이벤트-점검-196))
- 계약: [`docs/agent/spec/events.md`](../../agent/spec/events.md)
- 가이드: [`docs/developer/guide/08_event-tracking.md`](../guide/08_event-tracking.md)
- 공통 QA: [`08_common.md`](08_common.md) COM-30~32
