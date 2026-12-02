"use client";

import { useState } from "react";
import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";

import { AltArrowRightIcon } from "@solar-icons/react/linear";
import { useQueryClient } from "@tanstack/react-query";

import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { SettingRow } from "@/components/SettingRow/SettingRow";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { Switch } from "@/components/Switch/Switch";
import { Toast } from "@/components/Toast/Toast";
import { useScreen } from "@/hooks/useScreen";
import { useTimedToast } from "@/hooks/useTimedToast";
import { LOGIN_PATH } from "@/lib/auth/login-redirect";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import {
  useLogoutMutation,
  useProfileQuery,
  useUpdateProfileMutation,
} from "@/lib/queries/profile";

import { type Profile, PROVIDER_LABEL } from "../../_lib/profile";

import styles from "./SettingContainer.module.css";

type SettingModal = "logout" | "delete";

type SettingContainerProps = {
  /** 화면 값. 미리보기(app/dev)에서만 넘긴다. live면 서버 프로필을 쓴다 */
  profile?: Profile;
  /** 처음부터 열어 둘 모달. 미리보기용, 기본 닫힘 */
  initialModal?: SettingModal | null;
  /** 실제 화면. API 5·6·3을 붙인다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * p1.3 설정. 계정 카드, 프리미엄 이용권, 설정 행(가구원 수·알레르기 관리·토글 2개·로그아웃·계정 삭제).
 * 상태: 기본(p1.3-설정) / 로그아웃 모달(p1.3-설정-로그아웃) / 계정 삭제 모달(p1.3-설정-계정 삭제).
 */
export function SettingContainer({
  profile: profileProp,
  initialModal = null,
  live = false,
}: SettingContainerProps) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [modal, setModal] = useState<SettingModal | null>(initialModal);
  const profileQuery = useProfileQuery({ enabled: live && profileProp === undefined });
  const updateProfile = useUpdateProfileMutation();
  const logout = useLogoutMutation();
  const toast = useTimedToast<string>();
  const profile = profileProp ?? (live ? toProfile(profileQuery.data) : undefined);

  // null이면 서버(또는 미리보기) 값을 그대로 쓰고, 사용자가 토글하면 잠깐 덮어쓴다
  const [recipeOverride, setRecipeOverride] = useState<boolean | null>(null);
  const [notificationOverride, setNotificationOverride] = useState<boolean | null>(null);
  const recipeSupplement = recipeOverride ?? profile?.recipeSupplementEnabled ?? false;
  const notification = notificationOverride ?? profile?.notificationEnabled ?? false;

  // 모달은 주소가 없는 화면이라 열린 동안 화면 코드를 바꾼다(screen_viewed, X-Screen)
  useScreen("logout_modal", modal === "logout");
  useScreen("account_delete_modal", modal === "delete");

  const closeModal = () => setModal(null);

  const patchToggle = (
    setting_key: "recipe_supplement" | "notification",
    next: boolean,
    body: { recipeSupplementEnabled?: boolean; notificationEnabled?: boolean },
    setOverride: (value: boolean | null) => void,
  ) => {
    if (!live) {
      setOverride(next);
      return;
    }
    setOverride(next);
    track("setting_changed", { setting_key, new_value_bool: next });
    updateProfile.mutate(body, {
      onSuccess: () => setOverride(null),
      onError: (error) => {
        setOverride(null);
        trackErrorShown(error);
        toast.show(getErrorMessage(error));
      },
    });
  };

  const handleLogout = () => {
    if (!live) {
      closeModal();
      return;
    }
    logout.mutate(undefined, {
      onSuccess: () => {
        closeModal();
        window.location.assign(LOGIN_PATH);
      },
      onError: (error) => {
        // 로그아웃 API가 실패해도 로컬 세션·캐시는 비운다. 다시 로그인하게 보낸다
        trackErrorShown(error);
        queryClient.clear();
        closeModal();
        window.location.assign(LOGIN_PATH);
      },
    });
  };

  const handleDelete = () => {
    // 다른 화면으로 가기 전에 먼저 닫는다(blueprint §7.1)
    closeModal();
    // TODO: 카카오·구글은 API 9로 인증번호를 보낸 뒤 이동. 네이버는 이 화면 대신 재인증(auth_type=reauthenticate)
    router.push("/user/setting/account-deletion");
  };

  return (
    <>
      <SubHeader title="설정" />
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
              <p className={styles.accountLabel}>{PROVIDER_LABEL[profile.provider]}</p>
            ) : (
              <Skeleton width="5.5rem" height="1.25rem" />
            )}
            <dl className={styles.accountList}>
              <div className={styles.accountRow}>
                <dt className={styles.accountLabel}>가구원</dt>
                <dd className={styles.accountValue}>
                  {profile ? (
                    `${profile.householdSize}명`
                  ) : (
                    <Skeleton width="2rem" height="1.25rem" />
                  )}
                </dd>
              </div>
              <div className={styles.accountRow}>
                <dt className={styles.accountLabel}>알레르기</dt>
                <dd className={styles.accountValue}>
                  {profile ? (
                    `${profile.excludedIngredientCount}개`
                  ) : (
                    <Skeleton width="2rem" height="1.25rem" />
                  )}
                </dd>
              </div>
            </dl>
          </div>
        </section>

        <Link href="/user/setting/subscription" className={styles.premium}>
          <span className={styles.premiumIcon} aria-hidden="true">
            <Image src="/images/premium-sparkle.svg" alt="" width={18} height={18} />
          </span>
          <span className={styles.premiumLabel}>프리미엄 이용권</span>
          <span className={styles.premiumAction}>구독하기</span>
          <AltArrowRightIcon className={styles.premiumArrow} aria-hidden="true" />
        </Link>

        <div className={styles.rows}>
          <SettingRow
            label="가구원 수"
            value={profile && `${profile.householdSize}명`}
            placeholder=""
            href="/user/setting/household"
          />
          <SettingRow
            label="알레르기 관리"
            value={profile && `${profile.excludedIngredientCount}개`}
            placeholder=""
            href="/user/setting/excluded-ingredients"
          />
          <SettingRow
            label="레시피 재료 보충 여부"
            control={(labelId) => (
              <Switch
                aria-labelledby={labelId}
                checked={recipeSupplement}
                disabled={!profile || updateProfile.isPending}
                onCheckedChange={(next) =>
                  patchToggle(
                    "recipe_supplement",
                    next,
                    { recipeSupplementEnabled: next },
                    setRecipeOverride,
                  )
                }
              />
            )}
          />
          <SettingRow
            label="알림 받기"
            control={(labelId) => (
              <Switch
                aria-labelledby={labelId}
                checked={notification}
                disabled={!profile || updateProfile.isPending}
                onCheckedChange={(next) =>
                  patchToggle(
                    "notification",
                    next,
                    { notificationEnabled: next },
                    setNotificationOverride,
                  )
                }
              />
            )}
          />
          <SettingRow label="로그아웃" showValue={false} onClick={() => setModal("logout")} />
          <SettingRow label="계정 삭제" showValue={false} onClick={() => setModal("delete")} />
        </div>
      </main>

      <ConfirmModal
        isOpen={modal === "logout"}
        onClose={closeModal}
        onConfirm={handleLogout}
        title="로그아웃"
        message="로그아웃을 하시면 서비스를 이어서 사용하실 수 없습니다. 로그아웃하시겠습니까?"
        confirmLabel="로그아웃"
        tone="danger"
        isPending={logout.isPending}
      />
      <ConfirmModal
        isOpen={modal === "delete"}
        onClose={closeModal}
        onConfirm={handleDelete}
        title="계정 삭제"
        message="계정이 삭제되면 기존에 있던 데이터가 삭제될 수 있습니다. 계정을 삭제하시겠습니까?"
        confirmLabel="계정 삭제"
        tone="danger"
      />

      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </>
  );
}

function toProfile(
  data:
    | {
        provider: Profile["provider"];
        householdSize?: number | null;
        excludedIngredientCount: number;
        recipeSupplementEnabled: boolean;
        notificationEnabled: boolean;
      }
    | undefined,
): Profile | undefined {
  if (!data) return undefined;
  return {
    provider: data.provider,
    householdSize: data.householdSize ?? 0,
    excludedIngredientCount: data.excludedIngredientCount,
    recipeSupplementEnabled: data.recipeSupplementEnabled,
    notificationEnabled: data.notificationEnabled,
  };
}
