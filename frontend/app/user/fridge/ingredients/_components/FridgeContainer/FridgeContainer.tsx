"use client";

import { Suspense, useEffect, useRef, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";

import { AddIcon } from "@solar-icons/react/linear";

import { Chip } from "@/components/Chip/Chip";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ExpiryLabel, type ExpiryStatus } from "@/components/ExpiryLabel/ExpiryLabel";
import { IconButton } from "@/components/IconButton/IconButton";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { Snackbar, SNACKBAR_VISIBLE_MS } from "@/components/Snackbar/Snackbar";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { isApiError } from "@/lib/api/client";
import {
  COOK_FEEDBACK_QUERY_KEY,
  parseCookFeedbackRecipeId,
  submitCookFeedback,
} from "@/lib/cook-feedback";
import { addToCustomBasket } from "@/lib/custom-recipe-basket";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { formatDDay } from "@/lib/format";
import {
  CATEGORIES,
  type CategoryCode,
  formatAmount,
  getCategory,
  getIngredientImage,
  getStorage,
  type StorageCode,
  STORAGES,
} from "@/lib/ingredients";
import {
  type FridgeIngredientItem,
  useConsumeIngredientMutation,
  useIngredientsQuery,
  useIngredientSummaryQuery,
} from "@/lib/queries/ingredients";

import { TabScreenHeader } from "../../../../_components/TabScreenHeader/TabScreenHeader";
import {
  type FridgeIngredient,
  type FridgeNotice,
  STATUS_LABEL,
  STATUS_ORDER,
} from "../../_lib/fridge";
import { CookFeedbackSheet } from "../CookFeedbackSheet/CookFeedbackSheet";
import { EditTargetSheet } from "../EditTargetSheet/EditTargetSheet";
import { FridgeHero } from "../FridgeHero/FridgeHero";
import {
  type SheetKind,
  UseIngredientSheet,
  type UseKind,
} from "../UseIngredientSheet/UseIngredientSheet";

import styles from "./FridgeContainer.module.css";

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

/** 위치·종류 거르기는 한 번에 하나만(domain-rules 2) */
type PlaceFilter =
  { kind: "storage"; value: StorageCode } | { kind: "category"; value: CategoryCode };

type FridgeSheet = "location" | "category";

/** 사용·폐기 결과 토스트(피그마 p2-냉장고-재료 사용 여부 완료) */
/** 냉장고 화면 토스트(사용·폐기 결과, 미리보기용 식단표 결과 등) */
/** 커스텀 레시피(p4.1.2). 담은 재료 스낵바의 "레시피 만들기"가 이리로 간다(blueprint §4) */
const CUSTOM_RECIPE_HREF = "/user/recipe/custom";

type FridgeToast = { variant: "success" | "error"; message: string };

const USE_FAILED_MESSAGE = "재료 처리에 실패했습니다. 다시 시도해주세요";

/** 서버 목록 한 건을 화면 모양으로. status·dDay는 서버 값을 그대로 쓴다(dDay는 문구로만 바꿈) */
function toFridgeIngredient(item: FridgeIngredientItem): FridgeIngredient {
  return {
    id: item.id,
    name: item.name,
    categoryCode: item.categoryCode,
    imageUrl: item.imageUrl,
    storage: item.storage,
    amount: item.amount,
    unit: item.unit,
    expiryStatus: item.status,
    dDay: formatDDay(item.dDay),
    ingredientIds: item.ingredientIds,
  };
}

/** 양이 모자라거나 재료가 없을 때만 이유를 알리고, 나머지는 피그마 문구 */
function getUseFailedMessage(error: unknown): string {
  return isApiError(error) &&
    (error.code === "INSUFFICIENT_QUANTITY" || error.code === "INGREDIENT_NOT_FOUND")
    ? getErrorMessageByCode(error.code)
    : USE_FAILED_MESSAGE;
}

function getUseSuccessMessage(name: string, kind: UseKind): string {
  return kind === "USED" ? `${name}을(를) 사용하셨습니다` : `${name}을(를) 버리셨습니다`;
}

type FridgeContainerProps = {
  /** 실제 화면(/user/fridge/ingredients)에서 켠다. 켜면 목록(API 12)·요약(API 11)을 서버에서 불러오고, 꺼 두면 아래 값(미리보기용)만 쓴다 */
  live?: boolean;
  /** 재료 목록(API 12). 없으면 불러오는 중(p2-냉장고-스켈레톤). 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  ingredients?: FridgeIngredient[];
  /** 가장 급한 알림 한 줄. 없으면 알림 띠를 그리지 않는다 */
  notice?: FridgeNotice;
  /** 처음부터 열어 둘 시트. 미리보기용 */
  initialSheet?: FridgeSheet | null;
  /** 처음부터 사용 시트를 열 재료 id. 미리보기용(p2-냉장고-재료 사용 여부) */
  initialUseId?: number;
  /** 사용 시트에서 처음 고른 일(재료 담기·사용했어요·버렸어요). 미리보기용 */
  initialUseKind?: SheetKind;
  /** 사용·폐기 확인을 실패로 처리한다. 미리보기용(API를 붙이기 전 실패 토스트 확인) */
  simulateUseFailure?: boolean;
  /**
   * 처음부터 띄울 토스트. 미리보기용 시각 확인만(실제 배포 경로는 MealPlanWatchHost·FlashToastHost).
   * 운영 화면에서는 넘기지 않는다.
   */
  initialToast?: FridgeToast;
  /** 처음부터 레시피 추천 시트를 열 레시피 id. 미리보기용(p2-냉장고-레시피 추천 여부) */
  initialFeedbackRecipeId?: number;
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
 * 사용·폐기를 확인하면 시트를 닫고 결과 토스트("목살을(를) 사용하셨습니다" / 실패 문구)를 띄운다.
 * 시트의 "재료 담기"는 재료를 커스텀 레시피 재료 바구니에 담고(lib/custom-recipe-basket) 시트를 닫은 뒤,
 * "커스텀 재료 N개를 담았어요" + "레시피 만들기"(커스텀 레시피로 이동) 스낵바를 5초 띄운다. 커스텀 화면은 담은 재료를 미리 고른다.
 * 상태: 기본 / 불러오는 중 / 재료 사용 시트 / 사용·폐기 성공·실패 토스트 / 재료 위치 시트 / 재료 종류 시트 / 빈 냉장고 / 거른 결과 없음 / 불러오기 실패.
 * live면 서버 값을 쓴다. 단계·위치·종류 거르기는 목록 API 쿼리로 보내고(서버가 가까운 소비기한 순으로 줌), 요약 숫자는 거르기와 상관없는 전체 기준이다.
 * 행을 누르면 사용·폐기 시트가 열리고, 확인하면 API 18로 남은 양을 줄인다(0이 되면 서버가 지움).
 * 요리 차감(API 32) 뒤 ?cookFeedbackRecipeId=로 오면 "이 레시피 어땠나요?" 시트를 열고(#325), 보내기를 누르면 E50을 보낸다.
 */
export function FridgeContainer({
  live = false,
  ingredients: initialIngredients,
  notice,
  initialSheet = null,
  initialUseId,
  initialUseKind,
  simulateUseFailure = false,
  initialToast,
  initialFeedbackRecipeId,
  initialFeedbackRecommended,
  loadingOnly = false,
}: FridgeContainerProps) {
  const [localIngredients, setIngredients] = useState(initialIngredients ?? []);
  // 알림 띠는 재료 목록·요약과 따로 받는다. 요약이 실패해도 띠는 기본 문구로 그린다
  const toast = useTimedToast<FridgeToast>(initialToast ?? null);
  // 커스텀 재료에 담은 뒤 스낵바. 값은 바구니에 든 재료 수
  const basketSnackbar = useTimedToast<number>(null, SNACKBAR_VISIBLE_MS);
  // 미리보기에서 담은 재료. 샘플 id가 실제 재료와 겹칠 수 있어 기기 바구니에는 쓰지 않는다
  const [previewBasket, setPreviewBasket] = useState<number[]>([]);
  const router = useRouter();
  const [statusFilter, setStatusFilter] = useState<ExpiryStatus | null>(null);
  const [placeFilter, setPlaceFilter] = useState<PlaceFilter | null>(null);
  const [sheet, setSheet] = useState<FridgeSheet | null>(initialSheet);
  const [usingId, setUsingId] = useState<number | null>(initialUseId ?? null);
  // 요리를 마치고 온 레시피. 있으면 추천 시트가 열린다
  const [feedbackRecipeId, setFeedbackRecipeId] = useState<number | null>(
    initialFeedbackRecipeId ?? null,
  );

  // 서버에는 거르기를 그대로 보낸다. 요약은 거르기와 상관없이 전체 기준이라 따로 부른다
  const listQuery = useIngredientsQuery({
    enabled: live,
    filter: {
      status: statusFilter ?? undefined,
      storage: placeFilter?.kind === "storage" ? placeFilter.value : undefined,
      categoryCode: placeFilter?.kind === "category" ? placeFilter.value : undefined,
    },
  });
  const summaryQuery = useIngredientSummaryQuery({ enabled: live });

  const isLoading = live
    ? listQuery.isPending || summaryQuery.isPending
    : initialIngredients === undefined;
  // 목록을 못 받았을 때만 목록 자리에 오류 안내를 둔다. 요약만 실패하면 목록은 그대로 보인다
  const loadError = live ? listQuery.error : null;
  // 요약(개수)이 없으면 개수 자리를 비워 두지 않고 회색으로 둔다("0개"·"냉장고가 비어 있어요"로 잘못 읽히지 않게).
  // 요약만 실패한 경우는 창으로 돌아올 때·재료를 바꾼 뒤·목록 "다시 시도" 때 다시 받는다
  const showSkeleton = isLoading || (live && !summaryQuery.data);
  // 거르기를 바꾼 직후 새 목록이 오기 전까지는 이전 목록이 남아 있다. 제목·목록이 어긋나 보이지 않게 목록 자리를 회색으로 둔다
  const isListStale = live && listQuery.isPlaceholderData;

  const visible: FridgeIngredient[] = live
    ? (listQuery.data?.items ?? []).map(toFridgeIngredient)
    : localIngredients.filter(
        (item) =>
          (!statusFilter || item.expiryStatus === statusFilter) &&
          (!placeFilter ||
            (placeFilter.kind === "storage"
              ? item.storage === placeFilter.value
              : item.categoryCode === placeFilter.value)),
      );
  const counts: Record<ExpiryStatus, number> =
    live && summaryQuery.data
      ? {
          DANGER: summaryQuery.data.danger,
          SOON: summaryQuery.data.soon,
          OK: summaryQuery.data.ok,
        }
      : (Object.fromEntries(
          STATUS_ORDER.map((status) => [
            status,
            localIngredients.filter((item) => item.expiryStatus === status).length,
          ]),
        ) as Record<ExpiryStatus, number>);
  const total = live ? (summaryQuery.data?.total ?? 0) : localIngredients.length;
  // 빈 목록 문구: 요약이 없으면 거르기를 걸지 않은 빈 목록을 "냉장고가 비어 있음"으로 본다
  const isFridgeEmpty = live && !summaryQuery.data ? !statusFilter && !placeFilter : total === 0;

  // E19: 냉장고를 열어 요약 숫자가 처음 오면 한 번 보낸다(개발 모드의 이중 실행에도 한 번)
  const viewedTracked = useRef(false);
  useEffect(() => {
    const summary = summaryQuery.data;
    if (!live || !summary || viewedTracked.current) return;
    viewedTracked.current = true;
    track("fridge_list_viewed", {
      total_count: summary.total,
      danger_count: summary.danger,
      soon_count: summary.soon,
      ok_count: summary.ok,
    });
  }, [live, summaryQuery.data]);

  // E20: 거르기를 걸 때마다 한 번(푸는 것은 보내지 않음)
  const selectStatus = (status: ExpiryStatus | null) => {
    setStatusFilter(status);
    if (live && status)
      track("fridge_filter_applied", { filter_type: "status", filter_value: status });
  };
  const selectPlace = (filter: PlaceFilter) => {
    setPlaceFilter(filter);
    setSheet(null);
    if (live) {
      track("fridge_filter_applied", {
        filter_type: filter.kind === "storage" ? "location" : "category",
        filter_value: filter.value,
      });
    }
  };
  // 시트에서 "전체"를 고르면 그 종류(위치·종류)의 거르기만 푼다. 다른 쪽 거르기는 그대로 둔다
  const clearPlace = (kind: PlaceFilter["kind"]) => {
    setPlaceFilter((prev) => (prev?.kind === kind ? null : prev));
    setSheet(null);
  };
  // 목록 제목: 단계를 골랐으면 그 단계, 아니면 위험 재료 개수(피그마 p2-냉장고)
  const titleStatus = statusFilter ?? "DANGER";
  const titleCount = statusFilter ? visible.length : counts.DANGER;
  // 묶인 줄(#614)은 원본 id 중 어느 것으로 들어와도(알림의 ?use= 등) 그 줄을 연다
  const usingIngredient =
    (live ? visible : localIngredients).find(
      (item) =>
        item.id === usingId || (usingId !== null && !!item.ingredientIds?.includes(usingId)),
    ) ?? null;
  // 수정할 원본을 고르는 묶인 줄(#614). 원본이 하나면 시트 없이 바로 수정 화면으로 간다
  const [editGroup, setEditGroup] = useState<FridgeIngredient | null>(null);
  const consumeMutation = useConsumeIngredientMutation();

  const handleUse = (kind: UseKind, amount: number) => {
    const target = usingIngredient;
    // 다른 화면 요소(토스트)를 띄우기 전에 시트를 먼저 닫는다
    setUsingId(null);
    basketSnackbar.dismiss();
    if (!target) return;
    if (live) {
      // E25·E26(ingredient_used·ingredient_discarded)은 서버가 보낸다
      consumeMutation.mutate(
        { id: target.id, type: kind, amount },
        {
          onSuccess: () =>
            toast.show({ variant: "success", message: getUseSuccessMessage(target.name, kind) }),
          onError: (error) => {
            trackErrorShown(error);
            toast.show({ variant: "error", message: getUseFailedMessage(error) });
          },
        },
      );
      return;
    }
    if (simulateUseFailure) {
      toast.show({ variant: "error", message: USE_FAILED_MESSAGE });
      return;
    }
    // 지금은 화면 값에서 빼고, 0이 되면 지운다(서버도 0이면 재료를 지움)
    setIngredients((prev) =>
      prev.flatMap((item) => {
        if (item.id !== target.id) return [item];
        const remaining = Math.round((item.amount - amount) * 1000) / 1000;
        return remaining > 0 ? [{ ...item, amount: remaining }] : [];
      }),
    );
    toast.show({ variant: "success", message: getUseSuccessMessage(target.name, kind) });
  };

  const handleAddToCustom = () => {
    const target = usingIngredient;
    // 다른 화면 요소(스낵바)를 띄우기 전에 시트를 먼저 닫는다
    setUsingId(null);
    if (!target) return;
    let count: number;
    if (live) {
      count = addToCustomBasket(target.id).length;
    } else {
      const next = previewBasket.includes(target.id)
        ? previewBasket
        : [...previewBasket, target.id];
      setPreviewBasket(next);
      count = next.length;
    }
    // 토스트와 겹치지 않게 토스트는 내린다
    toast.dismiss();
    basketSnackbar.show(count);
  };

  const storageLabel =
    placeFilter?.kind === "storage" ? getStorage(placeFilter.value).label : "재료 위치";
  const categoryLabel =
    placeFilter?.kind === "category" ? getCategory(placeFilter.value).name : "재료 종류";

  return (
    <>
      <TabScreenHeader activeHref={LIST_PATH} notice={notice} isNoticeLoading={loadingOnly} />
      <main className={styles.main} aria-busy={showSkeleton || undefined}>
        <FridgeHero
          total={total}
          counts={counts}
          selectedStatus={statusFilter}
          onSelectStatus={selectStatus}
          isLoading={showSkeleton}
        />

        <section className={styles.panel} aria-labelledby="fridge-list-title">
          <div className={styles.titleRow}>
            {showSkeleton || isListStale ? (
              <>
                <h2 id="fridge-list-title" className={styles.srOnly}>
                  재료 목록
                </h2>
                <Skeleton width="7.5625rem" height="1.5rem" />
              </>
            ) : (
              <h2 id="fridge-list-title" className={styles.title}>
                <span data-status={titleStatus} className={styles.titleCount}>
                  {titleCount}개
                </span>
                의 {STATUS_LABEL[titleStatus]} 재료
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
            <Chip isSelected={placeFilter?.kind === "storage"} onClick={() => setSheet("location")}>
              {storageLabel}
            </Chip>
            <Chip
              isSelected={placeFilter?.kind === "category"}
              onClick={() => setSheet("category")}
            >
              {categoryLabel}
            </Chip>
          </div>

          {loadError ? (
            <ListErrorState
              message={getErrorMessage(loadError)}
              onRetry={() => {
                void listQuery.refetch();
                void summaryQuery.refetch();
              }}
              isRetrying={listQuery.isFetching}
            />
          ) : isLoading || isListStale ? (
            <div className={styles.skeletons}>
              <div className={styles.skeletonRow}>
                <Skeleton width="100%" height="3.125rem" />
              </div>
              <div className={styles.skeletonRow}>
                <Skeleton width="100%" height="3.125rem" />
              </div>
            </div>
          ) : visible.length === 0 ? (
            <EmptyState>
              {/* 피그마 p2-냉장고-빈 리스트. 거른 결과만 없을 때 문구는 피그마에 없어 따로 둔다 */}
              {isFridgeEmpty ? "냉장고에 재료가 없어요" : "조건에 맞는 재료가 없어요"}
            </EmptyState>
          ) : (
            <ul className={styles.list}>
              {visible.map((item) => (
                <li key={item.id}>
                  <IngredientRow
                    name={item.name}
                    imageSrc={getIngredientImage(item.categoryCode, item.imageUrl)}
                    imageFrame="square"
                    description={`${getStorage(item.storage).place} · ${formatAmount(item.amount, item.unit)}`}
                    trailing={<ExpiryLabel status={item.expiryStatus} text={item.dDay} />}
                    onClick={() => setUsingId(item.id)}
                    {...((item.ingredientIds?.length ?? 1) > 1
                      ? { onEdit: () => setEditGroup(item) }
                      : { editHref: `/user/fridge/ingredients/${item.id}/edit` })}
                  />
                </li>
              ))}
            </ul>
          )}
        </section>
      </main>

      {live && (
        <Suspense fallback={null}>
          <CookFeedbackFromUrl onFound={setFeedbackRecipeId} />
        </Suspense>
      )}
      <CookFeedbackSheet
        recipeId={feedbackRecipeId}
        initialRecommended={initialFeedbackRecommended}
        onClose={() => setFeedbackRecipeId(null)}
        onSubmit={(recipeId, recommended) => {
          setFeedbackRecipeId(null);
          if (live) submitCookFeedback(recipeId, recommended);
        }}
      />
      <EditTargetSheet
        ingredientIds={editGroup?.ingredientIds ?? null}
        name={editGroup?.name ?? ""}
        onClose={() => setEditGroup(null)}
        onSelect={(id) => {
          setEditGroup(null);
          router.push(`/user/fridge/ingredients/${id}/edit`);
        }}
      />
      <UseIngredientSheet
        ingredient={usingIngredient}
        onClose={() => setUsingId(null)}
        onConfirm={handleUse}
        onAddToCustom={handleAddToCustom}
        initialKind={initialUseKind}
      />
      <SelectSheet
        isOpen={sheet === "location"}
        onClose={() => setSheet(null)}
        title="재료 위치"
        options={STORAGE_OPTIONS}
        defaultValues={placeFilter?.kind === "storage" ? [placeFilter.value] : [ALL]}
        onConfirm={([value]) =>
          value === undefined || value === ALL
            ? clearPlace("storage")
            : selectPlace({ kind: "storage", value })
        }
      />
      <SelectSheet
        isOpen={sheet === "category"}
        onClose={() => setSheet(null)}
        title="재료 종류"
        options={CATEGORY_OPTIONS}
        defaultValues={placeFilter?.kind === "category" ? [placeFilter.value] : [ALL]}
        confirmLabel="완료"
        onConfirm={([value]) =>
          value === undefined || value === ALL
            ? clearPlace("category")
            : selectPlace({ kind: "category", value })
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
            action={{
              label: "레시피 만들기",
              onClick: () => {
                basketSnackbar.dismiss();
                router.push(CUSTOM_RECIPE_HREF);
              },
            }}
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

/**
 * 요리 차감 뒤 냉장고 주소(?cookFeedbackRecipeId=)에서 레시피 id를 읽어 추천 시트를 연다.
 * 연 뒤에는 주소에서 그 값을 빼서(화면 이동 없이 주소만 바꿈) 새로 고침·다시 들어올 때 또 뜨지 않게 한다.
 * 같은 레시피를 다시 요리하고 오면 주소 값이 다시 생기므로 또 열린다.
 */
function CookFeedbackFromUrl({ onFound }: { onFound: (recipeId: number) => void }) {
  const searchParams = useSearchParams();
  const recipeId = parseCookFeedbackRecipeId(searchParams.get(COOK_FEEDBACK_QUERY_KEY));

  useEffect(() => {
    if (recipeId === null) return;
    onFound(recipeId);
    const url = new URL(window.location.href);
    url.searchParams.delete(COOK_FEEDBACK_QUERY_KEY);
    window.history.replaceState(null, "", `${url.pathname}${url.search}${url.hash}`);
  }, [recipeId, onFound]);

  return null;
}
