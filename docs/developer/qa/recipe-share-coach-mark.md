# 레시피 공유하기 코치 마크 QA (#703, #726)

2026-12-09 사용자 결정 기준입니다. 대상은 서버 프로필에 유효한 내부 `userId`가 있는 전체 로그인 계정입니다(#726). 로그인 제공자나 특정 회원 번호로 제한하지 않습니다. 생성 결과의 저장 북마크는 모든 계정에서 유지합니다. 사용자 페이지에서 본인 소유의 저장·공유 가능한 레시피 상세를 열 때 안내합니다. 서버 `shareable`로 소유와 공유 가능 여부를 판별하며 식단표 진입은 제외합니다.

## 사전 조건과 초기화

- 프로필 응답에 내부 `userId`를 추가한 백엔드를 먼저 적용합니다. 이전 서버에서는 안내하지 않습니다.
- 일반 소셜 계정으로 로그인하고 기존 사용 가이드를 종료합니다. 테스트 로그인 화면이나 테스트 API에 의존하지 않습니다.
- 미리보기는 `/dev/p4/detail-share-coach`이며 계정·API·이력 기록 없이 배치와 종료를 확인할 수 있습니다.
- 서비스 개발자 도구 콘솔에서 다음을 실행하면 현재 검증할 계정의 이번 안내 이력만 초기화합니다. 실제 프로필 userId를 확인하고 아래 `userId`에 넣습니다. 다른 계정·기존 안내·로그인 정보는 삭제하지 않습니다.

```js
const userId = 10; // 예시: 실제 로그인한 검증 계정의 내부 userId로 교체
localStorage.removeItem(`remake:recipe-share-coach:v1:user:${userId}`);
location.reload();
```

이후 **사용자 페이지의 저장한 레시피 목록에서 직접 생성해 저장한 레시피를 엽니다.** 새로 생성할 필요는 없습니다. 생성 결과(`/user/recipe/results/<id>`)에서는 표시되지 않습니다. 초기화 후 새로고침은 같은 탭의 중복 방지 메모리를 비우는 데 필요합니다.

## 검증 시나리오

각 최초 노출 검사는 검증 대상 계정의 이력만 초기화한 뒤 시작합니다. 확대 전 tester10 이력 보존 검사는 기존 키를 초기화하지 않고 수행합니다.

| 시나리오 | 기대 결과 |
| --- | --- |
| 생성 직후 결과에서 저장·저장 취소·새로고침 | 기존 북마크 유지, 안내와 이력 없음 |
| 두 레시피 목록에서 미저장 레시피를 열고 북마크 저장(#737) | 성공 후 같은 레시피 상세로 전환, 기존 조건 충족 시 안내 |
| 목록 재진입 후 저장 대기·실패 | 결과 화면 유지, 실패 시 기존 오류 안내와 북마크 복구 |
| 위 전환 후 뒤로 가기 | 미저장 결과를 거치지 않고 원래 목록으로 복귀 |
| 저장한 본인 레시피 상세 첫 진입 | 케밥·시트·두 안내 표시, 실제 표시 후 이력 기록 |
| 이전에 저장한 본인 레시피 상세 | 신규 생성 없이도 첫 안내 대상 |
| 미저장·공유 불가·타인 공유 레시피 | 안내·이력 없음 |
| 식단표 경로 또는 mealPlanSlotId가 있는 진입 | 안내·이력 없음 |
| 데이터 로딩·재조회·실패 | 준비 전에 안내·이력 없음 |
| 다른 모달·기존 코치 마크 | 종료까지 대기, 동시에 표시하지 않음 |
| 확인·닫기·Esc·뒤로·딤 클릭 | 안내와 시트 동시 종료, 스크롤 해제·메뉴 포커스 복구 |
| 안내 중 삭제·공유 선택 | 비활성화, 변경 요청·공유 이동 없음 |
| 종료 후 일반 케밥 메뉴 | 기존 선택 메뉴, 공유·삭제 로직 유지 |
| 새로고침·다른 레시피·재진입·재로그인 | 재노출 없음 |
| KAKAO·NAVER·GOOGLE 계정 및 다른 회원 번호 | 각 계정의 첫 대상 상세에서 안내, 사용자별 이력 분리 |
| 확대 전에 이미 안내를 본 tester10 | 기존 이력 유지, 재노출 없음 |
| 비로그인·프로필 미확인·유효하지 않은 ID | 안내·이력 없음 |
| 저장소 접근 차단 | 안내 없이 기존 기능 이용 가능 |
| 320/360/430px, 가로 모드·회전·글자 확대 | 강조 위치 정상, 선이 설명문과 겹치지 않음 |
| Strict Mode·화면 이탈 | 중복 표시 없음, 리스너·스크롤 잠금 정리 |

문구는 “메뉴 열기”, “더보기 버튼을 눌러 메뉴를 열 수 있어요”, “공유하기”, “요리 사진과 함께 / 레시피를 공유할 수 있어요”입니다. 공유 연결선은 설명문 아래에서 12px 떨어져 시작합니다. 높이가 작은 가로 화면에서는 두 안내를 나란히 놓고 연결선을 숨깁니다.

## 전체 적용과 이력 유지

이력은 `remake:recipe-share-coach:v1:user:<userId>`의 `shown` 값입니다. 브라우저 데이터 삭제·다른 브라우저/기기에서는 다시 표시될 수 있습니다. 표시 후 저장소 쓰기만 거부되면 같은 탭에서는 메모리로 중복을 막지만 새로 열면 보장이 사라집니다.

`frontend/lib/recipe-share-coach-mark.ts`의 `RECIPE_SHARE_COACH_AUDIENCE`는 `all`입니다. 기존 tester10을 포함한 모든 노출 이력을 보존하도록 키 버전은 바꾸지 않고 이력 초기화나 마이그레이션도 하지 않습니다. 계정 전체 일회성을 보장하려면 서버 저장 API 합의가 필요합니다. 프로필의 `userId`는 사용자별 상태 구분에 계속 활용합니다.

## 변경 파일 안내

- 대상·상태·단위 검사: `frontend/lib/recipe-share-coach-mark.ts`, `frontend/lib/recipe-share-coach-mark.test.mjs`
- 상세 연결: `frontend/app/user/recipe/recipes/[id]/_components/RecipeDetailContainer/`, `_hooks/useRecipeShareCoach.ts`
- 안내 UI: 같은 상세 경로의 `_components/RecipeShareCoach/`, `_components/RecipeShareCoachSheet/`
- 공통 시트 재사용: `frontend/components/BottomSheet/BottomSheet.tsx`
- 미리보기: `frontend/app/dev/p4/_lib/states.tsx`
- 프로필 계약·검사: 백엔드 ProfileResponse·GetProfileUseCase·UserProfileService·UserProfileApiTest, 생성된 `frontend/lib/api/schema.d.ts`
- 정책 문서: `frontend/blueprint.md`, `docs/developer/frontend-blueprint.md`, `docs/agent/spec/api-summary.md`
