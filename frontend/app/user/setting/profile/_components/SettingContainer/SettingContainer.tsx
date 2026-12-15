"use client";

import Image from "next/image";
import Link from "next/link";

import { AltArrowRightIcon } from "@solar-icons/react/linear";

import { Button } from "@/components/Button/Button";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { ResultState } from "@/components/ResultState/ResultState";
import { SettingRow } from "@/components/SettingRow/SettingRow";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { Switch } from "@/components/Switch/Switch";
import { env } from "@/lib/env";
import { PRIVACY_POLICY_PATH, TERMS_OF_SERVICE_PATH } from "@/lib/legal/paths";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";
import { ABOUT_US_HREF, MY_RECIPES_HREF, SUBSCRIPTION_HREF } from "@/lib/navigation";

import {
  formatExcludedCount,
  formatHouseholdSize,
  formatRecipeCount,
  PROVIDER_LABEL,
} from "../../_lib/profile";
import { SitemapDrawer } from "../SitemapDrawer/SitemapDrawer";
import { type SettingContainerOptions, useSettingContainer } from "./hook";

import styles from "./settingContainer.module.css";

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
export function SettingContainer(options: SettingContainerOptions) {
  const setting = useSettingContainer(options);
  const { profile, recipeCount, loadError } = setting;

  if (loadError) {
    return (
      <>
        <SubHeader title="계정" />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="계정 정보를 불러오지 못했어요"
            description={loadError.message}
            action={<Button onClick={loadError.retry}>다시 시도</Button>}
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
                    (setting.isRecipeCountError ? null : (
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
                checked={setting.toggleValue("recipeSupplementEnabled")}
                disabled={setting.isToggleDisabled}
                onCheckedChange={(value) => setting.changeToggle("recipeSupplementEnabled", value)}
                className={styles.switch}
              />
            )}
          />
          <SettingRow
            label="사이트맵"
            showValue={false}
            onClick={setting.openSitemap}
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
            onClick={() => setting.openModal("logout")}
            className={styles.row}
          />
          <SettingRow
            label="계정 삭제"
            showValue={false}
            onClick={() => setting.openModal("delete")}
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

      <SitemapDrawer isOpen={setting.isSitemapOpen} onClose={setting.closeSitemap} />

      <ConfirmModal
        isOpen={setting.modal === "logout"}
        onClose={setting.closeModal}
        onConfirm={setting.logout}
        title="로그아웃"
        message="로그아웃하면 서비스를 이어서 사용할 수 없어요. 로그아웃할까요?"
        confirmLabel="로그아웃"
        tone="danger"
      />
      <ConfirmModal
        isOpen={setting.modal === "delete"}
        onClose={setting.closeModal}
        onConfirm={setting.startDeletion}
        title="계정 삭제"
        message="계정이 삭제되면 기존에 있던 데이터가 삭제될 수 있어요. 계정을 삭제할까요?"
        confirmLabel="계정 삭제"
        tone="danger"
        isPending={setting.isStartingDeletion}
      />
    </>
  );
}
