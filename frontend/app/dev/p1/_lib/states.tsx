// p1(로그인·온보딩·계정) 화면 상태 목록. /dev/p1이 이 순서로 목록을 보이고, /dev/p1/[state]가 하나를 그린다.
// 상태를 더하면 여기에 한 줄 추가한다(blueprint §3.1 7번). 실제 라우트는 컨테이너 기본값(빈 값·불러오는 중)을 쓰고, 마크업 확인용 값은 여기서만 넘긴다.

import { PRIVACY_POLICY } from "@/lib/legal/privacy-policy";
import { TERMS_OF_SERVICE } from "@/lib/legal/terms-of-service";

import { NotFoundContainer } from "../../../_components/NotFoundContainer/NotFoundContainer";
import { SplashContainer } from "../../../_components/SplashContainer/SplashContainer";
import { TimeoutContainer } from "../../../_components/TimeoutContainer/TimeoutContainer";
import { OAuthCallbackContainer } from "../../../public/auth/callback/[provider]/_components/OAuthCallbackContainer/OAuthCallbackContainer";
import { LoginContainer } from "../../../public/auth/login/_components/LoginContainer/LoginContainer";
import { LegalPageContainer } from "../../../public/legal/_components/LegalPageContainer/LegalPageContainer";
import { CoachMarkHost } from "../../../user/_components/CoachMarkHost/CoachMarkHost";
import { FridgeContainer } from "../../../user/fridge/ingredients/_components/FridgeContainer/FridgeContainer";
import { SAMPLE_INGREDIENTS, SAMPLE_NOTICE } from "../../../user/fridge/ingredients/_lib/fridge";
import { AllergiesContainer } from "../../../user/onboarding/allergies/_components/AllergiesContainer/AllergiesContainer";
import { HouseholdContainer } from "../../../user/onboarding/household/_components/HouseholdContainer/HouseholdContainer";
import { MyRecipesContainer } from "../../../user/recipe/my-recipes/_components/MyRecipesContainer/MyRecipesContainer";
import {
  SAMPLE_MY_RECIPES,
  SAMPLE_MY_SHARED_CARDS,
} from "../../../user/recipe/my-recipes/_lib/my-recipes";
import { AccountDeletionContainer } from "../../../user/setting/account-deletion/_components/AccountDeletionContainer/AccountDeletionContainer";
import { ExcludedIngredientsContainer } from "../../../user/setting/excluded-ingredients/_components/ExcludedIngredientsContainer/ExcludedIngredientsContainer";
import { SettingHouseholdContainer } from "../../../user/setting/household/_components/SettingHouseholdContainer/SettingHouseholdContainer";
import { SettingContainer } from "../../../user/setting/profile/_components/SettingContainer/SettingContainer";
import {
  SAMPLE_PREMIUM_PROFILE,
  SAMPLE_PROFILE,
  SAMPLE_RECIPE_COUNT,
} from "../../../user/setting/profile/_lib/profile";
import { SubscriptionContainer } from "../../../user/setting/subscription/_components/SubscriptionContainer/SubscriptionContainer";
import { SAMPLE_SUBSCRIPTION } from "../../../user/setting/subscription/_lib/subscription";
import type { PreviewState } from "../../_lib/preview";

export const P1_STATES: PreviewState[] = [
  {
    slug: "splash",
    label: "스플래쉬 (start → end 움직임, 실제 라우트 처음 상태)",
    route: "/",
    render: () => <SplashContainer />,
  },
  {
    slug: "splash-start",
    label: "스플래쉬 start",
    route: "/",
    render: () => <SplashContainer stillPhase="start" />,
  },
  {
    slug: "splash-end",
    label: "스플래쉬 end",
    route: "/",
    render: () => <SplashContainer stillPhase="end" />,
  },
  {
    slug: "login",
    label: "p1-로그인",
    route: "/public/auth/login",
    render: () => <LoginContainer recentProvider={null} />,
  },
  {
    slug: "login-recent",
    label: "p1-로그인-최근 로그인 (카카오)",
    route: "/public/auth/login",
    render: () => <LoginContainer recentProvider="kakao" />,
  },
  {
    slug: "login-terms",
    label: "이용 약관",
    route: "/public/legal/terms-of-service",
    render: () => <LegalPageContainer document={TERMS_OF_SERVICE} />,
  },
  {
    slug: "login-privacy",
    label: "개인정보 처리방침",
    route: "/public/legal/privacy-policy",
    render: () => <LegalPageContainer document={PRIVACY_POLICY} />,
  },
  {
    slug: "login-callback",
    label: "로그인 중 (처음 로그인·온보딩 전, 가운데 스피너)",
    route: "/public/auth/callback/kakao",
    render: () => <OAuthCallbackContainer />,
  },
  {
    slug: "login-callback-home",
    label: "로그인 중 (온보딩을 마친 계정이 로그인한 기기, 냉장고 스켈레톤)",
    route: "/public/auth/callback/kakao",
    render: () => <OAuthCallbackContainer initialOpensHome />,
  },
  {
    slug: "onboarding-household",
    label: "p1.1-가구원 수",
    route: "/user/onboarding/household",
    render: () => <HouseholdContainer />,
  },
  {
    slug: "onboarding-household-filled",
    label: "p1.1-가구원 수 포커스 (4명 입력)",
    route: "/user/onboarding/household",
    render: () => <HouseholdContainer defaultHouseholdSize="4" />,
  },
  {
    slug: "onboarding-household-error",
    label: "p1.1-가구원 수 (범위 밖 51명, 피그마 없음)",
    route: "/user/onboarding/household",
    render: () => <HouseholdContainer defaultHouseholdSize="51" />,
  },
  {
    slug: "onboarding-allergies",
    label: "p1.2-알러지 선택 (0개)",
    route: "/user/onboarding/allergies",
    render: () => <AllergiesContainer />,
  },
  {
    slug: "onboarding-allergies-selected",
    label: "p1.2-알러지 선택 포커스 (갑각류·굴)",
    route: "/user/onboarding/allergies",
    render: () => <AllergiesContainer defaultSelected={["CRUSTACEAN", "OYSTER"]} />,
  },
  {
    slug: "coach-mark",
    label: "사용 가이드(코치 마크): 온보딩 완료 직후 냉장고 위 (시작 → 냉장고 → 영수증 → 레시피)",
    route: "/user/fridge/ingredients",
    render: () => (
      <>
        <FridgeContainer ingredients={SAMPLE_INGREDIENTS} notice={SAMPLE_NOTICE} />
        <CoachMarkHost initialOpen />
      </>
    ),
  },
  // 공통 실패 화면(피그마 추가 화면). 주소가 따로 없어 실제로는 아무 주소에서나 보인다
  {
    slug: "not-found",
    label: "404: 없는 주소·notFound() (app/not-found.tsx)",
    route: "(없는 주소 어디서나)",
    render: () => <NotFoundContainer />,
  },
  {
    slug: "timeout",
    label: "타임 아웃: 처음 불러오기 시간 초과 (app/error.tsx)",
    route: "(시간 초과가 난 화면 주소 그대로)",
    render: () => <TimeoutContainer />,
  },
  {
    slug: "setting",
    label: "p1.3-설정 (화면 이름 계정)",
    route: "/user/setting/profile",
    render: () => <SettingContainer profile={SAMPLE_PROFILE} recipeCount={SAMPLE_RECIPE_COUNT} />,
  },
  {
    slug: "setting-premium",
    label: "p1.3-설정 (구독 중, 프리미엄 이용권 해지하기)",
    route: "/user/setting/profile",
    render: () => (
      <SettingContainer profile={SAMPLE_PREMIUM_PROFILE} recipeCount={SAMPLE_RECIPE_COUNT} />
    ),
  },
  {
    slug: "setting-sitemap",
    label: "p1.3-사이트맵 드로워",
    route: "/user/setting/profile",
    render: () => (
      <SettingContainer
        profile={SAMPLE_PROFILE}
        recipeCount={SAMPLE_RECIPE_COUNT}
        initialSitemapOpen
      />
    ),
  },
  {
    slug: "setting-loading",
    label: "p1.3-설정 (불러오는 중, 실제 라우트 처음 상태)",
    route: "/user/setting/profile",
    render: () => <SettingContainer />,
  },
  {
    slug: "setting-logout",
    label: "p1.3-설정-로그아웃",
    route: "/user/setting/profile",
    render: () => (
      <SettingContainer
        profile={SAMPLE_PROFILE}
        recipeCount={SAMPLE_RECIPE_COUNT}
        initialModal="logout"
      />
    ),
  },
  {
    slug: "setting-delete",
    label: "p1.3-설정-계정 삭제",
    route: "/user/setting/profile",
    render: () => (
      <SettingContainer
        profile={SAMPLE_PROFILE}
        recipeCount={SAMPLE_RECIPE_COUNT}
        initialModal="delete"
      />
    ),
  },
  {
    slug: "setting-household",
    label: "p1.3.1-가구원 설정",
    route: "/user/setting/household",
    render: () => <SettingHouseholdContainer />,
  },
  {
    slug: "setting-household-filled",
    label: "p1.3.1-가구원 설정 (3명 입력, 피그마 없음)",
    route: "/user/setting/household",
    render: () => <SettingHouseholdContainer defaultHouseholdSize="3" />,
  },
  {
    slug: "setting-excluded",
    label: "p1.3.2-알러지 재료 제외 (쇠고기)",
    route: "/user/setting/excluded-ingredients",
    render: () => <ExcludedIngredientsContainer defaultSelected={["BEEF"]} />,
  },
  {
    slug: "setting-excluded-empty",
    label: "p1.3.2-알러지 재료 제외 (0개, 피그마 없음)",
    route: "/user/setting/excluded-ingredients",
    render: () => <ExcludedIngredientsContainer defaultSelected={[]} />,
  },
  {
    slug: "account-deletion",
    label: "p1.3.3-계정 삭제",
    route: "/user/setting/account-deletion",
    render: () => <AccountDeletionContainer />,
  },
  {
    slug: "account-deletion-typing",
    label: "p1.3.3-계정 삭제-포커스 (1자리)",
    route: "/user/setting/account-deletion",
    render: () => (
      <AccountDeletionContainer defaultDigits={["1", "", "", "", "", ""]} initialFocusIndex={1} />
    ),
  },
  {
    slug: "account-deletion-complete",
    label: "p1.3.3-계정 삭제-액티브 (6자리)",
    route: "/user/setting/account-deletion",
    render: () => <AccountDeletionContainer defaultDigits={["1", "2", "3", "4", "5", "6"]} />,
  },
  {
    slug: "account-deletion-toast-invalid",
    label: "p1.3.3-계정 삭제-토스트-틀림",
    route: "/user/setting/account-deletion",
    render: () => (
      <AccountDeletionContainer
        defaultDigits={["1", "2", "3", "4", "5", "6"]}
        defaultErrorCode="DELETION_CODE_INVALID"
        persistToast
      />
    ),
  },
  {
    slug: "account-deletion-toast-expired",
    label: "p1.3.3-계정 삭제-토스트-만료",
    route: "/user/setting/account-deletion",
    render: () => (
      <AccountDeletionContainer
        defaultDigits={["1", "2", "3", "4", "5", "6"]}
        defaultErrorCode="DELETION_CODE_EXPIRED"
        persistToast
      />
    ),
  },
  {
    slug: "account-deletion-toast-locked",
    label: "p1.3.3-계정 삭제-토스트-횟수 초과",
    route: "/user/setting/account-deletion",
    render: () => (
      <AccountDeletionContainer
        defaultDigits={["1", "2", "3", "4", "5", "6"]}
        defaultErrorCode="DELETION_CODE_LOCKED"
        persistToast
      />
    ),
  },
  {
    slug: "subscription",
    label: "p1.3.4-구독하기 (약관 동의 전)",
    route: "/user/setting/subscription",
    render: () => <SubscriptionContainer subscription={SAMPLE_SUBSCRIPTION} />,
  },
  {
    slug: "subscription-notice",
    label: "p1.3.4-구독하기-유의사항 펼침",
    route: "/user/setting/subscription",
    render: () => <SubscriptionContainer subscription={SAMPLE_SUBSCRIPTION} initialOpenNotice />,
  },
  {
    slug: "subscription-loading",
    label: "p1.3.4-구독 관리 (불러오는 중, 실제 라우트 처음 상태)",
    route: "/user/setting/subscription",
    render: () => <SubscriptionContainer />,
  },
  {
    slug: "subscription-agreed",
    label: "p1.3.4-구독하기 (약관 동의, 피그마 없음)",
    route: "/user/setting/subscription",
    render: () => <SubscriptionContainer subscription={SAMPLE_SUBSCRIPTION} defaultAgreed />,
  },
  {
    slug: "subscription-terms",
    label: "p1.3.4 결제 약관 드로워",
    route: "/user/setting/subscription",
    render: () => <SubscriptionContainer subscription={SAMPLE_SUBSCRIPTION} initialOpenTerms />,
  },
  {
    slug: "subscription-active",
    label: "p1.3.4-해지하기 (구독 중)",
    route: "/user/setting/subscription",
    render: () => (
      <SubscriptionContainer
        subscription={{
          status: "ACTIVE",
          price: 9900,
          nextBillingDate: "2026-12-22",
          currentPeriodEnd: null,
        }}
      />
    ),
  },
  {
    slug: "subscription-cancel-scheduled",
    label: "p1.3.4-해지하기 (해지 예약, 피그마 없음)",
    route: "/user/setting/subscription",
    render: () => (
      <SubscriptionContainer
        subscription={{
          status: "CANCELED",
          price: 9900,
          nextBillingDate: "2026-12-22",
          currentPeriodEnd: "2026-12-21",
        }}
      />
    ),
  },
  {
    slug: "subscription-cancel",
    label: "p1.3.4-해지하기-모달",
    route: "/user/setting/subscription",
    render: () => (
      <SubscriptionContainer
        subscription={{
          status: "ACTIVE",
          price: 9900,
          nextBillingDate: "2026-12-22",
          currentPeriodEnd: null,
        }}
        initialOpenCancel
      />
    ),
  },
  {
    slug: "my-recipes",
    label: "p1.3.6-설정-나의 레시피-전체",
    route: "/user/recipe/my-recipes",
    render: () => (
      <MyRecipesContainer recipes={SAMPLE_MY_RECIPES} sharedCards={SAMPLE_MY_SHARED_CARDS} />
    ),
  },
  {
    slug: "my-recipes-shared",
    label: "p1.3.6-설정-나의 레시피-공유",
    route: "/user/recipe/my-recipes?tab=shared",
    render: () => (
      <MyRecipesContainer
        recipes={SAMPLE_MY_RECIPES}
        sharedCards={SAMPLE_MY_SHARED_CARDS}
        initialTab="shared"
      />
    ),
  },
  {
    slug: "my-recipes-favorite",
    label: "p1.3.6-설정-나의 레시피-즐겨찾기",
    route: "/user/recipe/my-recipes?tab=favorite",
    render: () => (
      <MyRecipesContainer
        recipes={SAMPLE_MY_RECIPES}
        sharedCards={SAMPLE_MY_SHARED_CARDS}
        initialTab="favorite"
      />
    ),
  },
  {
    slug: "my-recipes-sort",
    label: "p1.3.6-설정-나의 레시피-전체-바텀 시트 (레시피 정렬)",
    route: "/user/recipe/my-recipes",
    render: () => (
      <MyRecipesContainer
        recipes={SAMPLE_MY_RECIPES}
        sharedCards={SAMPLE_MY_SHARED_CARDS}
        initialSortOpen
      />
    ),
  },
  {
    slug: "my-recipes-empty",
    label: "p1.3.6-설정-나의 레시피 (빈 목록, 피그마 없음)",
    route: "/user/recipe/my-recipes",
    render: () => (
      <MyRecipesContainer
        recipes={{ totalCount: 0, content: [] }}
        sharedCards={{ totalCount: 0, content: [] }}
      />
    ),
  },
  {
    slug: "my-recipes-loading",
    label: "p1.3.6-설정-나의 레시피 (불러오는 중, 실제 라우트 처음 상태)",
    route: "/user/recipe/my-recipes",
    render: () => <MyRecipesContainer />,
  },
];
