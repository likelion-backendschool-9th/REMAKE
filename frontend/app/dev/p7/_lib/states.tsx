// p7(장바구니) 화면 상태 목록. /dev/p7이 이 순서로 목록을 보이고, /dev/p7/[state]가 하나를 그린다.
// 상태를 더하면 여기에 한 줄 추가한다(blueprint §3.1 7번). 실제 라우트는 컨테이너 기본값(불러오는 중)을 쓰고, 마크업 확인용 값은 여기서만 넘긴다.

import { CartContainer } from "../../../user/cart/cart-items/_components/CartContainer/CartContainer";
import { type CartItem, SAMPLE_CART_ITEMS } from "../../../user/cart/cart-items/_lib/cart";
import type { PreviewState } from "../../_lib/preview";

const ROUTE = "/user/cart/cart-items";
const NOTICE = { message: "당근의 소비기한이 임박했어요!", unreadCount: 2 };
/** 목살(레시피 3개)·양상추·마요네즈를 고른 상태. 묶은 줄은 안의 항목을 모두 골라야 체크된다 */
const SELECTED_THREE_LINES = [1, 2, 3, 4, 5];
/** 레시피가 하나뿐인 재료만 있는 장바구니(목살은 목살 필라프 하나) */
const ONE_RECIPE_EACH = SAMPLE_CART_ITEMS.filter((item) => item.id !== 2 && item.id !== 3);

const APPROXIMATE_ITEMS: CartItem[] = [
  {
    id: 21,
    recipeTitle: "고등어조림",
    name: "고춧가루",
    categoryCode: "SEASONING",
    amount: 7.5,
    unit: "G",
    approximate: true,
  },
  {
    id: 22,
    recipeTitle: "오이무침",
    name: "고춧가루",
    categoryCode: "SEASONING",
    amount: 5,
    unit: "G",
    approximate: false,
  },
  {
    id: 23,
    recipeTitle: "가지볶음",
    name: "다진마늘",
    categoryCode: "SEASONING",
    amount: 4,
    unit: "G",
    approximate: true,
  },
  {
    id: 24,
    recipeTitle: "가지볶음",
    name: "참기름",
    categoryCode: "SEASONING",
    amount: 15,
    unit: "ML",
    approximate: false,
  },
];

export const P7_STATES: PreviewState[] = [
  {
    slug: "cart-approximate",
    label: "p7-장바구니-근사 수량 (약 12.5g·약 4g·15ml)",
    route: ROUTE,
    render: () => (
      <CartContainer
        items={APPROXIMATE_ITEMS}
        notice={NOTICE}
        initialExpandedNames={["고춧가루", "다진마늘", "참기름"]}
      />
    ),
  },
  {
    slug: "cart",
    label: "p7-장바구니",
    route: ROUTE,
    render: () => <CartContainer items={SAMPLE_CART_ITEMS} notice={NOTICE} />,
  },
  {
    slug: "cart-selected",
    label: "p7-장바구니-항목 선택",
    route: ROUTE,
    render: () => (
      <CartContainer
        items={SAMPLE_CART_ITEMS}
        notice={NOTICE}
        initialSelectedIds={SELECTED_THREE_LINES}
      />
    ),
  },
  {
    slug: "cart-delete",
    label: "p7-장바구니-항목 삭제",
    route: ROUTE,
    render: () => (
      <CartContainer
        items={SAMPLE_CART_ITEMS}
        notice={NOTICE}
        initialSelectedIds={SELECTED_THREE_LINES}
        initialDeleteMode
      />
    ),
  },
  {
    slug: "cart-grouped",
    label: "p7-장바구니-레시피 리스트 펼치기 (목살, 레시피 3개)",
    route: ROUTE,
    render: () => (
      <CartContainer items={SAMPLE_CART_ITEMS} notice={NOTICE} initialExpandedNames={["목살"]} />
    ),
  },
  {
    slug: "cart-expanded-single",
    label: "p7-장바구니-레시피 리스트 펼치기 (양상추, 레시피 1개)",
    route: ROUTE,
    render: () => (
      <CartContainer items={ONE_RECIPE_EACH} notice={NOTICE} initialExpandedNames={["양상추"]} />
    ),
  },
  {
    slug: "cart-empty",
    label: "p7-장바구니-빈 리스트",
    route: ROUTE,
    render: () => <CartContainer items={[]} notice={NOTICE} />,
  },
  {
    slug: "cart-loading",
    label: "p7-장바구니-불러오는 중 (실제 라우트 처음 상태, 피그마 없음)",
    route: ROUTE,
    render: () => <CartContainer isPreview />,
  },
];
