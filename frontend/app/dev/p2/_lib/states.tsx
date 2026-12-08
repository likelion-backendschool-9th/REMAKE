// p2(냉장고) 화면 상태 목록. /dev/p2가 이 순서로 목록을 보이고, /dev/p2/[state]가 하나를 그린다.
// 상태를 더하면 여기에 한 줄 추가한다(blueprint §3.1 7번). 실제 라우트는 컨테이너 기본값을 쓴다.

import { QuickActionFab } from "../../../user/_components/QuickActionFab/QuickActionFab";
import { FridgeContainer } from "../../../user/fridge/ingredients/_components/FridgeContainer/FridgeContainer";
import { SAMPLE_INGREDIENTS, SAMPLE_NOTICE } from "../../../user/fridge/ingredients/_lib/fridge";
import {
  SAMPLE_DEFAULT_UNIT_DRAFT,
  SAMPLE_DETAIL,
  SAMPLE_EDITED_DRAFT,
  SAMPLE_FILLED_DRAFT,
} from "../../../user/fridge/ingredients/_lib/ingredient-form";
import { EditIngredientContainer } from "../../../user/fridge/ingredients/[id]/edit/_components/EditIngredientContainer/EditIngredientContainer";
import { AddIngredientContainer } from "../../../user/fridge/ingredients/new/_components/AddIngredientContainer/AddIngredientContainer";
import type { PreviewState } from "../../_lib/preview";

export const P2_STATES: PreviewState[] = [
  {
    slug: "fridge",
    label: "p2-냉장고",
    route: "/user/fridge/ingredients",
    render: () => <FridgeContainer ingredients={SAMPLE_INGREDIENTS} notice={SAMPLE_NOTICE} />,
  },
  {
    slug: "fridge-quick-actions",
    label: "p2-냉장고 + 플로팅 버튼(액션 전)",
    route: "/user/fridge/ingredients",
    render: () => (
      <>
        <FridgeContainer ingredients={SAMPLE_INGREDIENTS} notice={SAMPLE_NOTICE} />
        <QuickActionFab preview />
      </>
    ),
  },
  {
    slug: "fridge-quick-actions-open",
    label: "p2-냉장고 + 플로팅 버튼(액션 후)",
    route: "/user/fridge/ingredients",
    render: () => (
      <>
        <FridgeContainer ingredients={SAMPLE_INGREDIENTS} notice={SAMPLE_NOTICE} />
        <QuickActionFab preview initialOpen />
      </>
    ),
  },
  {
    slug: "fridge-skeleton",
    label: "p2-냉장고-스켈레톤 (실제 라우트 처음 상태)",
    route: "/user/fridge/ingredients",
    render: () => <FridgeContainer />,
  },
  {
    slug: "fridge-use",
    label: "p2-냉장고-재료 사용 여부 (쪽파)",
    route: "/user/fridge/ingredients",
    render: () => (
      <FridgeContainer ingredients={SAMPLE_INGREDIENTS} notice={SAMPLE_NOTICE} initialUseId={3} />
    ),
  },
  {
    slug: "fridge-use-add",
    label: "p2-냉장고-재료 담기 (쪽파, 커스텀 재료에 담기)",
    route: "/user/fridge/ingredients",
    render: () => (
      <FridgeContainer
        ingredients={SAMPLE_INGREDIENTS}
        notice={SAMPLE_NOTICE}
        initialUseId={3}
        initialUseKind="ADD"
      />
    ),
  },
  {
    slug: "fridge-use-discard",
    label: "p2-냉장고-재료 버렸어요 (쪽파)",
    route: "/user/fridge/ingredients",
    render: () => (
      <FridgeContainer
        ingredients={SAMPLE_INGREDIENTS}
        notice={SAMPLE_NOTICE}
        initialUseId={3}
        initialUseKind="DISCARDED"
      />
    ),
  },
  {
    slug: "fridge-use-fail",
    label: "p2-냉장고-재료 사용 여부 실패(확인을 누르면 실패 토스트)",
    route: "/user/fridge/ingredients",
    render: () => (
      <FridgeContainer
        ingredients={SAMPLE_INGREDIENTS}
        notice={SAMPLE_NOTICE}
        initialUseId={3}
        simulateUseFailure
      />
    ),
  },
  {
    slug: "fridge-cook-feedback",
    label: "p2-냉장고-레시피 추천 여부 (요리 차감 뒤, 보내기 꺼짐)",
    route: "/user/fridge/ingredients?cookFeedbackRecipeId=1",
    render: () => (
      <FridgeContainer
        ingredients={SAMPLE_INGREDIENTS}
        notice={SAMPLE_NOTICE}
        initialFeedbackRecipeId={1}
      />
    ),
  },
  {
    slug: "fridge-cook-feedback-selected",
    label: "p2-냉장고-레시피 추천 여부-선택 (추천해요)",
    route: "/user/fridge/ingredients?cookFeedbackRecipeId=1",
    render: () => (
      <FridgeContainer
        ingredients={SAMPLE_INGREDIENTS}
        notice={SAMPLE_NOTICE}
        initialFeedbackRecipeId={1}
        initialFeedbackRecommended
      />
    ),
  },
  {
    slug: "fridge-location",
    label: "p2-냉장고-재료 위치",
    route: "/user/fridge/ingredients",
    render: () => (
      <FridgeContainer
        ingredients={SAMPLE_INGREDIENTS}
        notice={SAMPLE_NOTICE}
        initialSheet="location"
      />
    ),
  },
  {
    slug: "fridge-category",
    label: "p2-재료 카테고리",
    route: "/user/fridge/ingredients",
    render: () => (
      <FridgeContainer
        ingredients={SAMPLE_INGREDIENTS}
        notice={SAMPLE_NOTICE}
        initialSheet="category"
      />
    ),
  },
  {
    slug: "fridge-empty",
    label: "p2-냉장고-빈 리스트",
    route: "/user/fridge/ingredients",
    render: () => <FridgeContainer ingredients={[]} notice={SAMPLE_NOTICE} />,
  },
  {
    slug: "fridge-meal-plan-done",
    label: "p2-냉장고-식단표 완성 토스트",
    route: "/user/fridge/ingredients",
    render: () => (
      <FridgeContainer
        ingredients={SAMPLE_INGREDIENTS}
        notice={{
          message: "11월 24일부터 5일 치 식단표가 완성됐어요",
          unreadCount: 1,
        }}
        initialToast={{ variant: "success", message: "식단표가 완성됐어요" }}
      />
    ),
  },
  {
    slug: "fridge-meal-plan-fail",
    label: "p2-냉장고-식단표 실패 토스트",
    route: "/user/fridge/ingredients",
    render: () => (
      <FridgeContainer
        ingredients={SAMPLE_INGREDIENTS}
        notice={{
          message:
            "식단표를 만들지 못했어요. 잠시 후 다시 만들어 주세요. 생성 횟수는 차감되지 않았어요",
          unreadCount: 1,
        }}
        initialToast={{ variant: "error", message: "식단표를 만들지 못했어요" }}
      />
    ),
  },
  {
    slug: "add",
    label: "p2.2-재료 추가",
    route: "/user/fridge/ingredients/new",
    render: () => <AddIngredientContainer />,
  },
  {
    slug: "add-filled",
    label: "p2.2-재료 추가-모두 채움(버튼 켜짐)",
    route: "/user/fridge/ingredients/new",
    render: () => <AddIngredientContainer initialDraft={SAMPLE_FILLED_DRAFT} />,
  },
  {
    slug: "add-name",
    label: "p2.2-재료 추가-재료명 시트",
    route: "/user/fridge/ingredients/new",
    render: () => <AddIngredientContainer initialSheet="name" />,
  },
  {
    slug: "add-category",
    label: "p2.2-재료 추가-카테고리 시트",
    route: "/user/fridge/ingredients/new",
    render: () => <AddIngredientContainer initialSheet="category" />,
  },
  {
    slug: "add-storage",
    label: "p2.2-재료 추가-보관 위치 시트",
    route: "/user/fridge/ingredients/new",
    render: () => <AddIngredientContainer initialSheet="storage" />,
  },
  {
    slug: "add-expiry",
    label: "p2.2-재료 추가-소비 기한 시트",
    route: "/user/fridge/ingredients/new",
    render: () => <AddIngredientContainer initialSheet="expiry" />,
  },
  {
    slug: "add-price",
    label: "p2.2-재료 추가-재료 가격 시트",
    route: "/user/fridge/ingredients/new",
    render: () => <AddIngredientContainer initialSheet="price" />,
  },
  {
    slug: "add-amount",
    label: "p2.2-재료 추가-수량 변경(사전에 없는 재료: 단위 칩)",
    route: "/user/fridge/ingredients/new",
    render: () => (
      <AddIngredientContainer initialDraft={SAMPLE_DEFAULT_UNIT_DRAFT} initialSheet="amount" />
    ),
  },
  {
    slug: "add-amount-catalog",
    label: "p2.2-재료 추가-수량 변경(사전 단위: 칩 없음)",
    route: "/user/fridge/ingredients/new",
    render: () => (
      <AddIngredientContainer initialDraft={SAMPLE_FILLED_DRAFT} initialSheet="amount" />
    ),
  },
  {
    slug: "edit",
    label: "p2.1-재료 수정-기본(바뀐 값 없음)",
    route: "/user/fridge/ingredients/1/edit",
    render: () => <EditIngredientContainer ingredient={SAMPLE_DETAIL} />,
  },
  {
    slug: "edit-loading",
    label: "p2.1-재료 수정-불러오는 중 (실제 라우트 처음 상태)",
    route: "/user/fridge/ingredients/1/edit",
    render: () => <EditIngredientContainer />,
  },
  {
    slug: "edit-changed",
    label: "p2.1-재료 수정",
    route: "/user/fridge/ingredients/1/edit",
    render: () => (
      <EditIngredientContainer ingredient={SAMPLE_DETAIL} initialDraft={SAMPLE_EDITED_DRAFT} />
    ),
  },
  {
    slug: "edit-expiry",
    label: "p2.1-재료 수정-소비 기한 시트",
    route: "/user/fridge/ingredients/1/edit",
    render: () => <EditIngredientContainer ingredient={SAMPLE_DETAIL} initialSheet="expiry" />,
  },
  {
    slug: "edit-amount",
    label: "p2.1-재료 수정-수량 변경(단위 칩 없음)",
    route: "/user/fridge/ingredients/1/edit",
    render: () => <EditIngredientContainer ingredient={SAMPLE_DETAIL} initialSheet="amount" />,
  },
  {
    slug: "edit-delete",
    label: "p2.1-재료 수정-삭제 확인(피그마 없음)",
    route: "/user/fridge/ingredients/1/edit",
    render: () => <EditIngredientContainer ingredient={SAMPLE_DETAIL} initialDeleteOpen />,
  },
];
