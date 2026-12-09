"use client";

import { Suspense } from "react";

import { AddIcon } from "@solar-icons/react/linear";

import { Chip } from "@/components/Chip/Chip";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ExpiryLabel } from "@/components/ExpiryLabel/ExpiryLabel";
import { IconButton } from "@/components/IconButton/IconButton";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { Snackbar } from "@/components/Snackbar/Snackbar";
import { Toast } from "@/components/Toast/Toast";
import {
  CATEGORIES,
  formatAmount,
  getIngredientImage,
  getStorage,
  STORAGES,
} from "@/lib/ingredients";

import { TabScreenHeader } from "../../../../_components/TabScreenHeader/TabScreenHeader";
import { type FridgeNotice, STATUS_LABEL } from "../../_lib/fridge";
import { CookFeedbackSheet } from "../CookFeedbackSheet/CookFeedbackSheet";
import { FridgeHero } from "../FridgeHero/FridgeHero";
import { type SheetKind, UseIngredientSheet } from "../UseIngredientSheet/UseIngredientSheet";
import { type FridgeContainerOptions, useCookFeedbackFromUrl, useFridgeContainer } from "./hook";

import styles from "./fridgeContainer.module.css";

const LIST_PATH = "/user/fridge/ingredients";
/** 위치·종류 시트 맨 위 "전체". 고르면 그 거르기를 풀고 모든 재료를 보인다 */
const ALL = "ALL";
const ALL_OPTION = { value: ALL, label: "전체" } as const;
const STORAGE_OPTIONS = [
  ALL_OPTION,
  ...STORAGES.map(({ code, label }) => ({ value: code, label })),
];
const CATEGORY_OPTIONS = [
  ALL_OPTION,
  ...CATEGORIES.map(({ code, name }) => ({ value: code, label: name })),
];

type FridgeContainerProps = FridgeContainerOptions & {
  /** 가장 급한 알림 한 줄. 없으면 알림 띠를 그리지 않는다 */
  notice?: FridgeNotice;
  /** 사용 시트에서 처음 고른 일(재료 담기·사용했어요·버렸어요). 미리보기용 */
  initialUseKind?: SheetKind;
  /** 추천 시트에서 처음부터 골라 둘 값. 미리보기용(p2-냉장고-레시피 추천 여부-선택) */
  initialFeedbackRecommended?: boolean;
  /**
   * 서버를 부르지 않고 불러오는 중(스켈레톤)만 그린다. 알림 띠도 불러오는 모양으로 둔다.
   * 소셜 로그인에서 돌아오는 화면이 로그인(API 1)을 기다리는 동안 쓴다. 로그인 쿠키가 없을 때라 조회하면 실패한다
   */
  loadingOnly?: boolean;
};

/**
 * p2 냉장고(메인). 메인 헤더, 재료 개수·요약 카드, 상태·위치·종류로 거른 재료 목록.
 * 행을 누르면 사용·폐기 시트, 오른쪽 >는 재료 수정, +는 재료 추가(domain-rules 2).
 * 요약 카드·위치·종류 칩은 다시 누르면 거르기가 풀린다(토글).
 * 사용·폐기를 확인하면 시트를 닫고 결과 토스트("목살을(를) 사용했어요" / 실패 문구)를 띄운다.
 * 시트의 "재료 담기"는 재료를 커스텀 레시피 재료 바구니에 담고(lib/custom-recipe-basket) 시트를 닫은 뒤,
 * "커스텀 재료 N개를 담았어요" + "레시피 만들기"(커스텀 레시피로 이동) 스낵바를 5초 띄운다. 커스텀 화면은 담은 재료를 미리 고른다.
 * 상태: 기본 / 불러오는 중 / 재료 사용 시트 / 사용·폐기 성공·실패 토스트 / 재료 위치 시트 / 재료 종류 시트 / 빈 냉장고 / 거른 결과 없음 / 불러오기 실패.
 * live면 서버 값을 쓴다. 단계·위치·종류 거르기는 목록 API 쿼리로 보내고(서버가 가까운 소비기한 순으로 줌), 요약 숫자는 거르기와 상관없는 전체 기준이다.
 * 행을 누르면 사용·폐기 시트가 열리고, 확인하면 API 18로 남은 양을 줄인다(0이 되면 서버가 지움).
 * 요리 차감(API 32) 뒤 ?cookFeedbackRecipeId=로 오면 "이 레시피 어땠나요?" 시트를 열고(#325), 보내기를 누르면 E50을 보낸다.
 * 상태와 동작은 ./hook.ts(useFridgeContainer), 이 화면만 쓰는 요청은 ./api.ts에 있다.
 */
export function FridgeContainer({
  notice,
  initialUseKind,
  initialFeedbackRecommended,
  loadingOnly = false,
  ...options
}: FridgeContainerProps) {
  const fridge = useFridgeContainer(options);
  const { toast, basketSnackbar, placeFilter } = fridge;

  return (
    <>
      <TabScreenHeader activeHref={LIST_PATH} notice={notice} isNoticeLoading={loadingOnly} />
      <main className={styles.main} aria-busy={fridge.showSkeleton || undefined}>
        <FridgeHero
          total={fridge.total}
          counts={fridge.counts}
          selectedStatus={fridge.statusFilter}
          onSelectStatus={fridge.selectStatus}
          isLoading={fridge.showSkeleton}
        />

        <section className={styles.panel} aria-labelledby="fridge-list-title">
          <div className={styles.titleRow}>
            {fridge.showSkeleton || fridge.isListStale ? (
              <>
                <h2 id="fridge-list-title" className={styles.srOnly}>
                  재료 목록
                </h2>
                <Skeleton width="7.5625rem" height="1.5rem" />
              </>
            ) : (
              <h2 id="fridge-list-title" className={styles.title}>
                <span data-status={fridge.titleStatus} className={styles.titleCount}>
                  {fridge.titleCount}개
                </span>
                의 {STATUS_LABEL[fridge.titleStatus]} 재료
              </h2>
            )}
            <IconButton
              href="/user/fridge/ingredients/new"
              icon={<AddIcon strokeWidth={1.8} />}
              iconSize={20}
              label="재료 추가"
              className={styles.add}
            />
          </div>

          <div className={styles.filters}>
            {/* 고른 칩을 눌러도 시트를 연다. 거르기를 풀려면 시트 맨 위 "전체"를 고른다 */}
            <Chip
              isSelected={placeFilter?.kind === "storage"}
              onClick={() => fridge.openSheet("location")}
            >
              {fridge.storageLabel}
            </Chip>
            <Chip
              isSelected={placeFilter?.kind === "category"}
              onClick={() => fridge.openSheet("category")}
            >
              {fridge.categoryLabel}
            </Chip>
          </div>

          {fridge.loadErrorMessage !== null ? (
            <ListErrorState
              message={fridge.loadErrorMessage}
              onRetry={fridge.retry}
              isRetrying={fridge.isRetrying}
            />
          ) : fridge.isLoading || fridge.isListStale ? (
            <div className={styles.skeletons}>
              <div className={styles.skeletonRow}>
                <Skeleton width="100%" height="3.125rem" />
              </div>
              <div className={styles.skeletonRow}>
                <Skeleton width="100%" height="3.125rem" />
              </div>
            </div>
          ) : fridge.visible.length === 0 ? (
            <EmptyState>
              {/* 피그마 p2-냉장고-빈 리스트. 거른 결과만 없을 때 문구는 피그마에 없어 따로 둔다 */}
              {fridge.isFridgeEmpty ? "냉장고에 재료가 없어요" : "조건에 맞는 재료가 없어요"}
            </EmptyState>
          ) : (
            <ul className={styles.list}>
              {fridge.visible.map((item) => (
                <li key={item.id}>
                  <IngredientRow
                    name={item.name}
                    imageSrc={getIngredientImage(item.categoryCode, item.imageUrl)}
                    imageFrame="square"
                    description={`${getStorage(item.storage).place} · ${formatAmount(item.amount, item.unit)}`}
                    trailing={<ExpiryLabel status={item.expiryStatus} text={item.dDay} />}
                    onClick={() => fridge.openUseSheet(item.id)}
                    editHref={`/user/fridge/ingredients/${item.id}/edit`}
                  />
                </li>
              ))}
            </ul>
          )}
        </section>
      </main>

      {fridge.live && (
        <Suspense fallback={null}>
          <CookFeedbackFromUrl onFound={fridge.setFeedbackRecipeId} />
        </Suspense>
      )}
      <CookFeedbackSheet
        recipeId={fridge.feedbackRecipeId}
        initialRecommended={initialFeedbackRecommended}
        onClose={fridge.closeFeedback}
        onSubmit={fridge.submitFeedback}
      />
      <UseIngredientSheet
        ingredient={fridge.usingIngredient}
        onClose={fridge.closeUseSheet}
        onConfirm={fridge.handleUse}
        onAddToCustom={fridge.handleAddToCustom}
        initialKind={initialUseKind}
      />
      <SelectSheet
        isOpen={fridge.sheet === "location"}
        onClose={fridge.closeSheet}
        title="재료 위치"
        options={STORAGE_OPTIONS}
        defaultValues={placeFilter?.kind === "storage" ? [placeFilter.value] : [ALL]}
        onConfirm={([value]) =>
          value === undefined || value === ALL
            ? fridge.clearPlace("storage")
            : fridge.selectPlace({ kind: "storage", value })
        }
      />
      <SelectSheet
        isOpen={fridge.sheet === "category"}
        onClose={fridge.closeSheet}
        title="재료 종류"
        options={CATEGORY_OPTIONS}
        defaultValues={placeFilter?.kind === "category" ? [placeFilter.value] : [ALL]}
        confirmLabel="완료"
        onConfirm={([value]) =>
          value === undefined || value === ALL
            ? fridge.clearPlace("category")
            : fridge.selectPlace({ kind: "category", value })
        }
      />

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value.message}
          </Toast>
        )}
        {basketSnackbar.value !== null && (
          <Snackbar
            action={{ label: "레시피 만들기", onClick: fridge.goToCustomRecipe }}
            isLeaving={basketSnackbar.isLeaving}
            onLeft={basketSnackbar.remove}
          >
            커스텀 재료 {basketSnackbar.value}개를 담았어요
          </Snackbar>
        )}
      </div>
    </>
  );
}

/** 주소(?cookFeedbackRecipeId=)를 읽는 부분. useSearchParams를 쓰므로 Suspense 안에 따로 둔다 */
function CookFeedbackFromUrl({ onFound }: { onFound: (recipeId: number) => void }) {
  useCookFeedbackFromUrl(onFound);
  return null;
}
