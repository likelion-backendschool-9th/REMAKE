# 이벤트 발행·적재 점검 (#196)

WBS 10.6 / [#196](https://github.com/likelion-backendschool-9th/REMAKE/issues/196). 정의서 80개 이벤트가 **실제로 한 번만** 쌓이는지 추적하는 QA 기록입니다. 계약 이름 정합은 `#172`·`EventContractTest`가 담당하고, 이 문서는 **발행 지점·누락**을 봅니다.

조사 기준: `dev` (2026-12-02), `EventName` 80개(CLIENT 45 · SERVER 35).

## 요약

| 구분                                    | 상태                                                                               |
| --------------------------------------- | ---------------------------------------------------------------------------------- |
| 계약(이름·주체·허용 속성)               | 통과 (`EventContractTest`)                                                         |
| SERVER 발행 지점(main `EventName` 참조) | **35/35 있음** (`EventEmissionSiteTest`)                                           |
| CLIENT `track()` 호출                   | **44/45** (아래 미연결 1개). 설정 E14~E16은 #97                                    |
| 공통 전송                               | `#332` / PR #387 — `POST /api/v1/user/events`, 401이 로그인 풀림으로 이어지지 않음 |
| 속성 소문자·storage 대문자              | `#172` 반영. 기존 대문자 행은 Flyway `V30`                                         |
| 화면 코드                               | `Screen` 41개(+UNKNOWN)                                                            |

## SERVER (35) — 발행 지점 있음

모두 `backend/src/main/java`에서 `EventName.*` 참조가 있습니다. 대표 경로:

| 영역      | 이벤트                       | 비고                                                    |
| --------- | ---------------------------- | ------------------------------------------------------- |
| 인증      | E09~E11, E13, E17~E18        | OAuth·온보딩·탈퇴                                       |
| 구독      | E84~E89                      | 시작·실패·갱신·해지·종료·환불. E86은 자동결제 Job(#168) |
| 냉장고    | E22, E25~E27                 | 추가·사용·폐기·만료 Job                                 |
| 영수증    | E30·E31·E34                  | OCR·저장                                                |
| 레시피    | E07(일부), E40·E41, E44, E49 | 생성·실패·저장·요리완료                                 |
| 식단      | E07(일부), E53·E54, E79~E81  | Job 완료·칸 삭제·교체                                   |
| 장바구니  | E62·E82                      | `AddCartItemsUseCase`·냉장고 이동                       |
| 알림      | E66                          | 임박·식단 완료/실패 포함                                |
| 공유·보상 | E72·E74·E75                  | 게시·신고·주간 보상 Job                                 |

수동 적재 확인(방법 V)은 영역 QA 표의 이벤트 행을 따른다. 이 표는 “호출 코드가 있다”까지만 보장한다.

## CLIENT (45) — `track()` 연결 현황

### 연결됨 (44)

`app_opened`, `screen_viewed`, `error_shown`, `login_started`, `onboarding_step_completed`, `setting_changed`, `excluded_ingredients_updated`, `logout_confirmed`, `fridge_list_viewed`, `fridge_filter_applied`, `ingredient_add_started`, `ingredient_edited`, `ingredient_deleted`, `receipt_scan_started`, `receipt_item_edited`, `receipt_item_added_manually`, `receipt_result_abandoned`, `receipt_list_viewed`, `receipt_detail_viewed`, `receipt_deleted`, `consumption_pattern_viewed`, `recipe_generate_started`, `recipe_regenerated`, `recipe_detail_viewed`, `recipe_unsaved`, `recipe_favorited`, `recipe_saved_list_viewed`, `step_play_started`, `cook_deduct_viewed`, `cook_feedback_answered`, `meal_plan_setup_viewed`, `meal_plan_generate_started`, `meal_plan_overlap_answered`, `meal_calendar_viewed`, `meal_day_viewed`, `meal_slot_opened`, `cart_viewed`, `cart_amount_changed`, `cart_items_deleted`, `notification_banner_clicked`, `notification_list_viewed`, `ranking_viewed`, `shared_recipe_viewed`, `shared_write_started`

### 아직 화면에서 안 보냄 (1)

기능 담당이 해당 화면 연동 PR에서 `track(...)`을 붙인다. QA(#196)가 대신 구현하지 않는다.

| 이벤트                          | 권장 담당 영역 | 비고                 |
| ------------------------------- | -------------- | -------------------- |
| `subscription_checkout_started` | 인증 FE        | 카드 등록 시작(#169) |

## 중복·전송·시드

| 항목                         | 상태                                                                                 |
| ---------------------------- | ------------------------------------------------------------------------------------ |
| SERVER/CLIENT 이중 기록      | 규칙은 “한 행동 한 쪽”. 결과성(OCR·AI·저장·차감)은 SERVER만. 화면 조회·시작은 CLIENT |
| 새로고침 시 CLIENT 이중 전송 | PR #397에서 keepalive 큐 처리 수정(리뷰 중이면 배포 전 확인)                         |
| `is_seed`                    | 데모 시드만 true. 지표는 `is_seed = false`                                           |
| 보관 180일                   | 정기 삭제 Job 있음                                                                   |
| 전송 실패                    | `createApiTransport`가 화면을 막지 않음(keep/drop)                                   |

## 할 일 (#196)

- [x] SERVER 발행 지점 전수(코드 참조) + 회귀 테스트
- [x] CLIENT 연결/미연결 목록 작성
- [ ] 미연결 CLIENT 1개(`subscription_checkout_started`)를 #169 PR에 붙였는지 재확인
- [ ] P0 경로 수동/자동으로 events 1회 적재·중복 없음 확인(AUTH·냉장고·영수증 스캔·레시피·식단·알림)
- [ ] 구독 Job·주간 보상·장바구니 세 경로 적재 확인
- [ ] 개인정보 필터·공통 헤더(`X-Screen` 등) 스모크

## 참고

- 계약: [`docs/agent/spec/events.md`](../../agent/spec/events.md)
- 가이드: [`docs/developer/guide/08_event-tracking.md`](../guide/08_event-tracking.md)
- 공통 QA: [`08_common.md`](08_common.md) COM-30~32
