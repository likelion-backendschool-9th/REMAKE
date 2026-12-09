import { useState } from "react";
import { useRouter } from "next/navigation";

import { useProfileQuery, useUpdateProfileMutation } from "@/hooks/profile";
import { useSavedRecipesInfiniteQuery } from "@/hooks/recipes";
import { useScreen } from "@/hooks/useScreen";
import {
  ACCOUNT_DELETION_PATH,
  requestDeletionCode,
  startNaverReauth,
} from "@/lib/auth/account-deletion";
import { LOGIN_PATH } from "@/lib/auth/login-redirect";
import { logout } from "@/lib/auth/logout";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { pushForward } from "@/lib/nav-transition";
import { SETTINGS_HREF } from "@/lib/navigation";

import type { Profile } from "../../_lib/profile";

export type SettingModal = "logout" | "delete";

/** 토글(레시피 재료 보충 여부). API 6 필드 이름과 E14 setting_key. 알림 받기는 피그마 12/8에서 빠졌다(설정 자체를 없앰, PR #702 리뷰) */
const TOGGLES = {
  recipeSupplementEnabled: "recipe_supplement",
} as const;

export type ToggleField = keyof typeof TOGGLES;

export type SettingContainerOptions = {
  /** 실제 화면. API 5로 값을 받고 토글·로그아웃을 서버에 저장한다. 미리보기(/dev)는 끈다 */
  live?: boolean;
  /** 미리보기 값. 없으면 불러오는 중으로 그린다(live면 쓰지 않는다) */
  profile?: Profile;
  /** 미리보기 레시피 수. 없으면 불러오는 중(live는 API 33 totalCount) */
  recipeCount?: number;
  /** 처음부터 열어 둘 모달. 미리보기용, 기본 닫힘 */
  initialModal?: SettingModal | null;
  /** 사이트맵 드로워를 처음부터 열어 둔다. 미리보기용, 기본 닫힘 */
  initialSitemapOpen?: boolean;
};

/**
 * 계정 화면의 상태와 동작: 프로필(API 5)·레시피 수(API 33 totalCount), 토글 저장(API 6, E14),
 * 로그아웃, 계정 삭제 시작(카카오·구글은 인증번호 API 9, 네이버는 재인증), 모달·사이트맵 드로워.
 */
export function useSettingContainer({
  live = false,
  profile: previewProfile,
  recipeCount: previewRecipeCount,
  initialModal = null,
  initialSitemapOpen = false,
}: SettingContainerOptions) {
  const router = useRouter();
  const [modal, setModal] = useState<SettingModal | null>(initialModal);
  const [isSitemapOpen, setIsSitemapOpen] = useState(initialSitemapOpen);
  const [isLoggingOut, setIsLoggingOut] = useState(false);
  const [isStartingDeletion, setIsStartingDeletion] = useState(false);
  // 미리보기에서 누른 토글 값. 실제 화면은 서버 값을 쓴다
  const [previewToggles, setPreviewToggles] = useState<Partial<Record<ToggleField, boolean>>>({});
  const query = useProfileQuery({ enabled: live });
  // 레시피 수는 나의 레시피·레시피 홈 기본 보기와 같은 캐시(전체·최신 저장순 첫 페이지)에서 읽는다
  const recipesQuery = useSavedRecipesInfiniteQuery(
    { filter: "ALL", sort: "SAVED_DESC" },
    { enabled: live },
  );
  const updateProfile = useUpdateProfileMutation();
  // 모달은 주소가 없는 화면이라 열린 동안 화면 코드를 바꾼다(screen_viewed, X-Screen)
  useScreen("logout_modal", modal === "logout");
  useScreen("account_delete_modal", modal === "delete");

  const profile: Profile | undefined = live ? query.data : previewProfile;
  const recipeCount = live ? recipesQuery.data?.pages[0]?.totalCount : previewRecipeCount;

  const closeModal = () => setModal(null);

  const showError = (error: unknown) => {
    trackErrorShown(error);
    showFlashToast(getErrorMessage(error), "error", SETTINGS_HREF);
  };

  const toggleValue = (field: ToggleField): boolean => {
    const pending = updateProfile.isPending ? updateProfile.variables?.[field] : undefined;
    return pending ?? previewToggles[field] ?? profile?.[field] ?? false;
  };

  const changeToggle = (field: ToggleField, value: boolean) => {
    if (!live) {
      setPreviewToggles((prev) => ({ ...prev, [field]: value }));
      return;
    }
    updateProfile.mutate(
      { [field]: value },
      {
        onSuccess: () =>
          track("setting_changed", { setting_key: TOGGLES[field], new_value_bool: value }),
        onError: showError,
      },
    );
  };

  const handleLogout = async () => {
    closeModal();
    if (!live || isLoggingOut) return;
    setIsLoggingOut(true);
    try {
      await logout();
    } catch (error) {
      setIsLoggingOut(false);
      showError(error);
      return;
    }
    // 이전 계정의 화면 값이 남지 않게 페이지를 새로 연다
    window.location.replace(LOGIN_PATH);
  };

  const handleDelete = async () => {
    if (!live) {
      // 다른 화면으로 가기 전에 먼저 닫는다(blueprint §7.1)
      closeModal();
      pushForward(router, ACCOUNT_DELETION_PATH);
      return;
    }
    if (!profile || isStartingDeletion) return;
    if (profile.provider === "NAVER") {
      // 네이버는 인증번호 대신 재인증으로 본인을 확인한다. 돌아오는 화면(/public/auth/callback/naver)이 삭제한다
      const url = startNaverReauth();
      closeModal();
      if (!url) {
        // 앱 키가 빠진 배포(설정 실수)이거나 저장소를 못 쓰는 브라우저
        showFlashToast(getErrorMessage(null), "error", SETTINGS_HREF);
        return;
      }
      window.location.assign(url);
      return;
    }
    // 카카오·구글: 인증번호를 보내는 동안(메일 발송) 모달을 연 채 버튼을 막는다
    setIsStartingDeletion(true);
    try {
      await requestDeletionCode();
    } catch (error) {
      setIsStartingDeletion(false);
      closeModal();
      // ACCOUNT_EMAIL_MISSING(이메일 없음), DELETION_CODE_LOCKED(5번 틀린 뒤 10분) 등은 서버 문구 그대로
      showError(error);
      return;
    }
    closeModal();
    pushForward(router, ACCOUNT_DELETION_PATH);
  };

  return {
    profile,
    recipeCount,
    /** 레시피 수를 못 받음(목록 오류). 빈칸으로 둔다. 다시 받기는 나의 레시피 화면에서 한다 */
    isRecipeCountError: live && recipesQuery.isError,
    /** 프로필을 처음부터 받지 못함. 없으면 null */
    loadError:
      live && query.isError && !query.data
        ? { message: getErrorMessage(query.error), retry: () => void query.refetch() }
        : null,
    modal,
    openModal: setModal,
    closeModal,
    isSitemapOpen,
    openSitemap: () => setIsSitemapOpen(true),
    closeSitemap: () => setIsSitemapOpen(false),
    toggleValue,
    changeToggle,
    /** 값을 받기 전이나 저장 중에는 누르지 못한다(요청이 겹치지 않게) */
    isToggleDisabled: (live && !profile) || updateProfile.isPending,
    logout: () => void handleLogout(),
    startDeletion: () => void handleDelete(),
    /** 인증번호를 보내는 동안(메일 발송) 다시 누르지 못하게 한다 */
    isStartingDeletion,
  };
}
