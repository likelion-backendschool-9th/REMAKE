"use client";

import { useState } from "react";
import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";

import { AltArrowRightIcon } from "@solar-icons/react/linear";

import { Button } from "@/components/Button/Button";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { ResultState } from "@/components/ResultState/ResultState";
import { SettingRow } from "@/components/SettingRow/SettingRow";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { Switch } from "@/components/Switch/Switch";
import { useScreen } from "@/hooks/useScreen";
import {
  ACCOUNT_DELETION_PATH,
  requestDeletionCode,
  startNaverReauth,
} from "@/lib/auth/account-deletion";
import { LOGIN_PATH } from "@/lib/auth/login-redirect";
import { logout } from "@/lib/auth/logout";
import { env } from "@/lib/env";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { PRIVACY_POLICY_PATH, TERMS_OF_SERVICE_PATH } from "@/lib/legal/paths";
import { pushForward, TRANSITION_FORWARD } from "@/lib/nav-transition";
import { ABOUT_US_HREF, MY_RECIPES_HREF, SETTINGS_HREF, SUBSCRIPTION_HREF } from "@/lib/navigation";
import { useProfileQuery, useUpdateProfileMutation } from "@/lib/queries/profile";
import { useSavedRecipesInfiniteQuery } from "@/lib/queries/recipes";

import {
  formatExcludedCount,
  formatHouseholdSize,
  formatRecipeCount,
  type Profile,
  PROVIDER_LABEL,
} from "../../_lib/profile";
import { SitemapDrawer } from "../SitemapDrawer/SitemapDrawer";

import styles from "./SettingContainer.module.css";

type SettingModal = "logout" | "delete";

/** 토글(레시피 재료 보충 여부). API 6 필드 이름과 E14 setting_key. 알림 받기는 피그마 12/8에서 빠졌다(설정 자체를 없앰, PR #702 리뷰) */
const TOGGLES = {
  recipeSupplementEnabled: "recipe_supplement",
} as const;

type ToggleField = keyof typeof TOGGLES;

type SettingContainerProps = {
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
 * p1.3 계정(피그마 프레임 이름 p1.3-설정, 12/8 화면 이름을 계정으로 바꿈). 계정 카드(로그인 방법·레시피·가구원·알레르기),
 * 프리미엄 이용권, 행(나의 레시피·가구원 수·알레르기 관리·레시피 재료 보충 여부·사이트맵·이용 약관·개인정보 처리방침·로그아웃·계정 삭제),
 * 맨 아래 "Remake about us"(누르면 About us 팀 소개)와 그 아래 앱 버전(package.json version, 빌드 때 넣음).
 * 레시피 수는 저장 목록(API 33 전체 보기)의 totalCount이고, "나의 레시피"를 누르면 나의 레시피(p1.3.6)로 간다.
 * 프리미엄 이용권 오른쪽은 기본 회원 "구독하기", 구독 중(plan PREMIUM, 피그마 6419:7553) "해지하기"이고 둘 다 구독 화면으로 간다.
 * 상태: 불러오는 중 / 기본(p1.3-설정) / 불러오기 실패 / 로그아웃 모달(p1.3-설정-로그아웃) / 계정 삭제 모달(p1.3-설정-계정 삭제)
 * / 사이트맵 드로워(p1.3-사이트맵 드로워).
 * 값은 API 5, 토글은 API 6으로 바로 저장하고 E14 setting_changed를 보낸다(#97). 저장 중에는 누른 값을 먼저 보여 준다.
 * 알림 받기 토글은 피그마 12/8에서 빠졌다. 모든 회원이 알림을 받는다(PR #702 리뷰).
 * 계정 삭제(#98): 카카오·구글은 인증번호(API 9)를 보낸 뒤 인증번호 화면으로, 네이버는 재인증 화면으로 보낸다.
 */
export function SettingContainer({
  live = false,
  profile: previewProfile,
  recipeCount: previewRecipeCount,
  initialModal = null,
  initialSitemapOpen = false,
}: SettingContainerProps) {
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

  if (live && query.isError && !query.data) {
    return (
      <>
        <SubHeader title="계정" />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="계정 정보를 불러오지 못했어요"
            description={getErrorMessage(query.error)}
            action={<Button onClick={() => void query.refetch()}>다시 시도</Button>}
          />
        </main>
      </>
    );
  }

  const accountLabel = profile && PROVIDER_LABEL[profile.provider];
  const householdLabel = profile && formatHouseholdSize(profile.householdSize);
  const excludedLabel = profile && formatExcludedCount(profile.excludedIngredientCount);
  const recipeLabel = recipeCount === undefined ? undefined : formatRecipeCount(recipeCount);

  return (
    <>
      <SubHeader title="계정" />
      <main className={styles.main}>
        <section
          className={styles.account}
          aria-labelledby="setting-account-title"
          aria-busy={!profile || undefined}
        >
          <h2 id="setting-account-title" className={styles.accountTitle}>
            계정
          </h2>
          <div className={styles.accountBody}>
            {profile ? (
              <p className={styles.accountLabel}>{accountLabel}</p>
            ) : (
              <Skeleton width="5.5rem" height="1.25rem" />
            )}
            <dl className={styles.accountList}>
              <div className={styles.accountRow}>
                <dt className={styles.accountLabel}>레시피</dt>
                <dd className={styles.accountValue}>
                  {/* 레시피 수를 못 받으면(목록 오류) 빈칸으로 둔다. 다시 받기는 나의 레시피 화면에서 한다 */}
                  {recipeLabel ??
                    (live && recipesQuery.isError ? null : (
                      <Skeleton width="2rem" height="1.25rem" />
                    ))}
                </dd>
              </div>
              <div className={styles.accountRow}>
                <dt className={styles.accountLabel}>가구원</dt>
                <dd className={styles.accountValue}>
                  {profile ? householdLabel : <Skeleton width="2rem" height="1.25rem" />}
                </dd>
              </div>
              <div className={styles.accountRow}>
                <dt className={styles.accountLabel}>알레르기</dt>
                <dd className={styles.accountValue}>
                  {profile ? excludedLabel : <Skeleton width="2rem" height="1.25rem" />}
                </dd>
              </div>
            </dl>
          </div>
        </section>

        <Link
          href={SUBSCRIPTION_HREF}
          className={styles.premium}
          transitionTypes={[...TRANSITION_FORWARD]}
        >
          <span className={styles.premiumIcon} aria-hidden="true">
            <Image src="/images/premium-sparkle.svg" alt="" width={18} height={18} />
          </span>
          <span className={styles.premiumLabel}>프리미엄 이용권</span>
          {/* 구독 여부를 받기 전에는 글자를 비워 둔다(구독 중인 회원에게 "구독하기"가 잠깐 보이지 않게) */}
          {profile ? (
            <span className={styles.premiumAction}>
              {profile.plan === "PREMIUM" ? "해지하기" : "구독하기"}
            </span>
          ) : (
            <Skeleton width="3.25rem" height="1.25rem" />
          )}
          <AltArrowRightIcon className={styles.premiumArrow} aria-hidden="true" />
        </Link>

        <div className={styles.rows}>
          <SettingRow
            label="나의 레시피"
            value={recipeLabel}
            placeholder=""
            href={MY_RECIPES_HREF}
            className={styles.row}
          />
          <SettingRow
            label="가구원 수"
            value={householdLabel}
            placeholder=""
            href="/user/setting/household"
            className={styles.row}
          />
          <SettingRow
            label="알레르기 관리"
            value={excludedLabel}
            placeholder=""
            href="/user/setting/excluded-ingredients"
            className={styles.row}
          />
          <SettingRow
            label="레시피 재료 보충 여부"
            className={styles.row}
            control={(labelId) => (
              <Switch
                aria-labelledby={labelId}
                checked={toggleValue("recipeSupplementEnabled")}
                // 값을 받기 전이나 저장 중에는 누르지 못한다(요청이 겹치지 않게)
                disabled={(live && !profile) || updateProfile.isPending}
                onCheckedChange={(value) => changeToggle("recipeSupplementEnabled", value)}
                className={styles.switch}
              />
            )}
          />
          <SettingRow
            label="사이트맵"
            showValue={false}
            onClick={() => setIsSitemapOpen(true)}
            className={styles.row}
          />
          {/* 공개 약관 페이지로 간다. 뒤로 가기는 이 화면으로 돌아온다(LegalPageContainer) */}
          <SettingRow
            label="이용 약관"
            showValue={false}
            href={TERMS_OF_SERVICE_PATH}
            className={styles.row}
          />
          <SettingRow
            label="개인정보 처리방침"
            showValue={false}
            href={PRIVACY_POLICY_PATH}
            className={styles.row}
          />
          <SettingRow
            label="로그아웃"
            showValue={false}
            onClick={() => setModal("logout")}
            className={styles.row}
          />
          <SettingRow
            label="계정 삭제"
            showValue={false}
            onClick={() => setModal("delete")}
            className={styles.row}
          />
          <div className={styles.about}>
            <Link
              href={ABOUT_US_HREF}
              className={styles.aboutLink}
              transitionTypes={[...TRANSITION_FORWARD]}
            >
              Remake about us
            </Link>
            <p>version {env.appVersion}</p>
          </div>
        </div>
      </main>

      <SitemapDrawer isOpen={isSitemapOpen} onClose={() => setIsSitemapOpen(false)} />

      <ConfirmModal
        isOpen={modal === "logout"}
        onClose={closeModal}
        onConfirm={() => void handleLogout()}
        title="로그아웃"
        message="로그아웃하면 서비스를 이어서 사용할 수 없어요. 로그아웃할까요?"
        confirmLabel="로그아웃"
        tone="danger"
      />
      <ConfirmModal
        isOpen={modal === "delete"}
        onClose={closeModal}
        onConfirm={() => void handleDelete()}
        title="계정 삭제"
        message="계정이 삭제되면 기존에 있던 데이터가 삭제될 수 있어요. 계정을 삭제할까요?"
        confirmLabel="계정 삭제"
        tone="danger"
        // 인증번호를 보내는 동안(메일 발송) 다시 누르지 못하게 한다
        isPending={isStartingDeletion}
      />
    </>
  );
}
