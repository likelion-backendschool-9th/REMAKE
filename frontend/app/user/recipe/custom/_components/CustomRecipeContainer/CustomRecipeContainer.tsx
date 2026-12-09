"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { InfoBox } from "@/components/InfoBox/InfoBox";
import { ResultState } from "@/components/ResultState/ResultState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { SettingRow } from "@/components/SettingRow/SettingRow";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { Stepper } from "@/components/Stepper/Stepper";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { type AllergenCode, ALLERGENS } from "@/lib/allergens";
import { clearCustomBasket, readCustomBasket, setCustomBasket } from "@/lib/custom-recipe-basket";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { formatDDay } from "@/lib/format";
import { replaceTab, TRANSITION_FORWARD } from "@/lib/nav-transition";
import { useIngredientsQuery } from "@/lib/queries/ingredients";
import {
  useExcludedIngredientsQuery,
  useProfileQuery,
  useUpdateProfileMutation,
} from "@/lib/queries/profile";
import { type GenerateRecipeVariables, useGenerateRecipeMutation } from "@/lib/queries/recipes";

import { RecipeGenerationStatus } from "../../../../_components/RecipeGenerationStatus/RecipeGenerationStatus";
import { markRecipeQuotaNotice, recipeResultPath } from "../../../../_lib/recipe-generation";
import { RECIPE_HOME_PATH } from "../../../_lib/recipe";
import {
  COOK_TIMES,
  CUISINES,
  type CustomOptions,
  type CustomRecipeDefaults,
  isPickableIngredient,
  METHODS,
  SERVINGS_MAX,
  SERVINGS_MIN,
  TASTES,
  TOOLS,
} from "../../_lib/custom-recipe";
import { AllergenDrawer } from "../AllergenDrawer/AllergenDrawer";
import { IngredientPickerDrawer } from "../IngredientPickerDrawer/IngredientPickerDrawer";

import styles from "./CustomRecipeContainer.module.css";

/** 한 가지만 고르는 옵션 시트(맛·시간·도구·방식·유형). 순서·제목은 피그마 p4.1.2 */
const OPTION_SHEETS = [
  { key: "taste", title: "원하는 맛", options: TASTES },
  { key: "cookTime", title: "조리 시간", options: COOK_TIMES },
  { key: "tool", title: "조리 도구", options: TOOLS },
  { key: "method", title: "조리 방식", options: METHODS },
  { key: "cuisine", title: "요리 유형", options: CUISINES },
] as const;

/** 냉장고에서 담아 둔 재료 중 레시피에 쓸 수 없는 재료(만료·비조리)를 처음 선택에서 뺐을 때 */
const UNPICKABLE_DROPPED_MESSAGE = "해당 재료는 레시피 재료로 추가할 수 없어요";

type OptionKey = (typeof OPTION_SHEETS)[number]["key"];
type Panel = OptionKey | "ingredients" | "allergens";

const EMPTY_OPTIONS: CustomOptions = {
  taste: null,
  cookTime: null,
  tool: null,
  method: null,
  cuisine: null,
};

type CustomRecipeContainerProps = {
  /** 가구원 수·냉장고 재료. 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  defaults?: CustomRecipeDefaults;
  /** 처음부터 열어 둘 시트·드로워. 미리보기용 */
  initialPanel?: Panel | null;
  /** 미리 골라 둘 재료. 미리보기용(피그마 드로워 액티브) */
  initialIngredientIds?: number[];
  /** 미리 골라 둘 알레르기 재료. 미리보기용 */
  initialAllergens?: AllergenCode[];
  /** true면 프로필(API 5)·냉장고 재료(API 12)를 불러오고 생성(API 28)을 실제로 보낸다. 미리보기(app/dev)는 false */
  live?: boolean;
};

/** 마지막으로 보낸 생성 조건. 다시 시도할 때 그대로 다시 보낸다 */
type GenerationRequest = {
  body: GenerateRecipeVariables["body"];
  servings: number;
  optionCount: number;
};

/**
 * p4.1.2 커스텀 레시피. 식사 인원(필수, 기본 가구원 수) + 재료(내 냉장고)·맛·시간·도구·방식·유형·알레르기 재료를
 * 고르고 "레시피 생성"(API 28, 하루 횟수 차감). 고르기만 하고 직접 쓰는 칸은 없다(domain-rules 4).
 * 상태: 기본 / 재료 선택 드로워(디세이블·액티브) / 옵션 시트 5개 / 알레르기 재료 드로워.
 * 냉장고 재료 시트에서 "커스텀 재료에 담기"로 담아 둔 재료(lib/custom-recipe-basket)는 지금 냉장고에 있는 것만 미리 고른다.
 * 재료를 다시 고르면 바구니도 같이 바꾸고, 생성에 성공하면 바구니를 비운다.
 */
export function CustomRecipeContainer({
  defaults,
  live = false,
  ...rest
}: CustomRecipeContainerProps) {
  // defaults를 직접 넘기면(미리보기) 요청하지 않는다
  const shouldFetch = live && !defaults;
  const profileQuery = useProfileQuery({ enabled: shouldFetch });
  const ingredientsQuery = useIngredientsQuery({ enabled: shouldFetch });
  const excludedQuery = useExcludedIngredientsQuery({ enabled: shouldFetch });

  const profile = profileQuery.data;
  const ingredients = ingredientsQuery.data;
  const excluded = excludedQuery.data;
  // 내 제외·알레르기(API 7) 조회가 실패해도 커스텀 생성 화면 전체를 막지 않고 잠금 알레르기만 비운다.
  // 서버가 레시피 생성 시 프로필 알레르기를 항상 합집합으로 제외한다
  const excludedSettled = excluded !== undefined || excludedQuery.isError;
  const resolvedDefaults: CustomRecipeDefaults | undefined =
    defaults ??
    (shouldFetch && profile && ingredients && excludedSettled
      ? {
          householdSize: profile.householdSize ?? 1,
          ingredients: ingredients.items.map((item) => ({
            id: item.id,
            name: item.name,
            categoryCode: item.categoryCode,
            imageUrl: item.imageUrl,
            storage: item.storage,
            amount: item.amount,
            unit: item.unit,
            expiryStatus: item.status,
            dDay: formatDDay(item.dDay),
            isExpired: item.dDay < 0,
            ingredientIds: item.ingredientIds,
          })),
          recipeSupplementEnabled: profile.recipeSupplementEnabled,
          myAllergens: excluded?.allergenCodes ?? [],
        }
      : undefined);

  if (resolvedDefaults) {
    return (
      <CustomRecipeForm
        defaults={resolvedDefaults}
        live={live}
        supplementEnabled={profile?.recipeSupplementEnabled ?? false}
        isPremium={profile?.plan === "PREMIUM"}
        {...rest}
      />
    );
  }

  if (shouldFetch && (profileQuery.isError || ingredientsQuery.isError)) {
    return (
      <>
        <SubHeader title="커스텀 레시피" backHref="/user/recipe/saved-recipes" />
        <main className={styles.main}>
          <ResultState
            variant="error"
            title="정보를 불러오지 못했어요"
            description={getErrorMessage(profileQuery.error ?? ingredientsQuery.error)}
            action={
              <Button
                onClick={() => {
                  if (profileQuery.isError) void profileQuery.refetch();
                  if (ingredientsQuery.isError) void ingredientsQuery.refetch();
                  if (excludedQuery.isError) void excludedQuery.refetch();
                }}
              >
                다시 시도
              </Button>
            }
          />
        </main>
      </>
    );
  }

  return (
    <>
      <SubHeader title="커스텀 레시피" backHref="/user/recipe/saved-recipes" />
      <main className={styles.main} aria-busy="true">
        <Skeleton width="100%" height="34rem" radius="0.75rem" />
      </main>
    </>
  );
}

function CustomRecipeForm({
  defaults,
  live = false,
  supplementEnabled = false,
  isPremium = false,
  initialPanel = null,
  initialIngredientIds = [],
  initialAllergens = [],
}: Omit<CustomRecipeContainerProps, "defaults"> & {
  defaults: CustomRecipeDefaults;
  /** E39 supplement_enabled(프로필의 재료 보충 설정) */
  supplementEnabled?: boolean;
  /** 프리미엄이면 횟수 소진 화면에 구독 안내를 두지 않는다(API 5 plan) */
  isPremium?: boolean;
}) {
  const router = useRouter();
  const generateMutation = useGenerateRecipeMutation();
  const updateProfileMutation = useUpdateProfileMutation();
  const toast = useTimedToast<{ variant: "default" | "error"; message: string }>();
  const [generationError, setGenerationError] = useState<unknown>(null);
  /** 현재 화면에서 기다리고 있는 생성 요청이 있는지(이탈하면 바로 false로 풀어 즉시 재시도 가능) */
  const [isGenerating, setIsGenerating] = useState(false);
  const mountedRef = useRef(false);
  /** 같은 렌더 틱 중복 제출 방지용 활성 요청 플래그 */
  const activeRef = useRef(false);
  /** 생성 요청 번호. 뒤로 가기·재시도로 번호가 바뀐 옛 요청의 응답은 무시한다 */
  const attemptRef = useRef(0);
  /** 진행 중인 AI 요청 취소용 컨트롤러 */
  const abortControllerRef = useRef<AbortController | null>(null);
  const [lastRequest, setLastRequest] = useState<GenerationRequest | null>(null);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      attemptRef.current += 1;
      abortControllerRef.current?.abort();
      abortControllerRef.current = null;
      activeRef.current = false;
    };
  }, []);

  const [servings, setServings] = useState(defaults.householdSize);
  // 실제 화면은 냉장고에서 담아 둔 재료로 시작한다. 지금 냉장고에 없는 재료는 조용히 빼고,
  // 레시피에 쓸 수 없는 재료(만료·비조리, 선택창과 같은 기준)는 빼고 알린다. 미리보기는 넘긴 값
  const [initialSelection] = useState(() => {
    if (!live) return { ids: initialIngredientIds, droppedCount: 0 };
    // 담을 때와 지금 사이에 묶음(#614)이 바뀌었으면 담아 둔 id가 대표 id가 아닐 수 있어, 원본 id로도 그 줄을 찾는다
    const byId = new Map(
      defaults.ingredients.flatMap((item) =>
        (item.ingredientIds ?? [item.id]).map((id) => [id, item] as const),
      ),
    );
    // 같은 묶음의 원본 id가 여럿 담겨 있어도 한 줄로 센다
    const inFridge = [
      ...new Set(
        readCustomBasket().flatMap((id) => {
          const item = byId.get(id);
          return item ? [item] : [];
        }),
      ),
    ];
    const ids = inFridge.filter(isPickableIngredient).map((item) => item.id);
    return { ids, droppedCount: inFridge.length - ids.length };
  });
  const myAllergens = defaults.myAllergens ?? [];
  const [ingredientIds, setIngredientIds] = useState<number[]>(initialSelection.ids);
  const [options, setOptions] = useState<CustomOptions>(EMPTY_OPTIONS);
  const [extraAllergens, setExtraAllergens] = useState<AllergenCode[]>(() =>
    initialAllergens.filter((code) => !myAllergens.includes(code)),
  );
  const [panel, setPanel] = useState<Panel | null>(initialPanel);

  // 뺀 재료가 있으면 한 번 알리고, 담아 둔 목록에서도 빼서 다음에 열 때 다시 알리지 않는다
  const { show: showToast } = toast;
  useEffect(() => {
    if (initialSelection.droppedCount === 0) return;
    setCustomBasket(initialSelection.ids);
    showToast({ variant: "default", message: UNPICKABLE_DROPPED_MESSAGE });
  }, [initialSelection, showToast]);

  const closePanel = () => setPanel(null);
  // 표시·생성 요청에는 지금 고를 수 있는 재료만 쓴다(화면을 연 동안 소비기한이 지난 재료 등은 빠진다)
  const pickableIngredients = defaults.ingredients.filter(isPickableIngredient);
  const selectedIngredients = pickableIngredients.filter((item) => ingredientIds.includes(item.id));
  const selectedIngredientIds = selectedIngredients.map((item) => item.id);
  const ingredientsLabel = selectedIngredients.map((item) => item.name).join(" · ");
  const allergensLabel = ALLERGENS.filter(
    ({ code }) => myAllergens.includes(code) || extraAllergens.includes(code),
  )
    .map(({ name }) => name)
    .join(" · ");

  /** 생성 요청을 보낸다(E39 기록 후 API 28). 처음 제출과 다시 시도가 함께 쓴다 */
  const startGeneration = (request: GenerationRequest, supplementOverride?: boolean) => {
    if (!live || activeRef.current) return;
    abortControllerRef.current?.abort();
    const controller = new AbortController();
    abortControllerRef.current = controller;
    attemptRef.current += 1;
    const attempt = attemptRef.current;
    activeRef.current = true;
    setIsGenerating(true);
    setGenerationError(null);

    track("recipe_generate_started", {
      recipe_mode: "custom",
      servings: request.servings,
      option_count: request.optionCount,
      supplement_enabled: supplementOverride ?? supplementEnabled,
    });
    generateMutation.mutate(
      { body: request.body, signal: controller.signal },
      {
        onSuccess: (data) => {
          if (!mountedRef.current || attemptRef.current !== attempt) return;
          abortControllerRef.current = null;
          activeRef.current = false;
          setIsGenerating(false);
          // 결과 화면에서 남은 횟수 토스트(0회면 스낵바)를 한 번 띄운다
          markRecipeQuotaNotice(data.id);
          // 담아 둔 재료로 레시피를 만들었으니 바구니를 비운다
          clearCustomBasket();
          if (new URL(window.location.href).searchParams.get("from") === "recipe-home") {
            // 직전 기록이 레시피 홈이면 선택 화면만 결과로 교체한다.
            router.replace(recipeResultPath(data.id), {
              transitionTypes: [...TRANSITION_FORWARD],
            });
          } else {
            // 다른 화면에서 시작했으면 선택 화면 자리에 홈을 남긴 뒤 결과로 이동한다.
            replaceTab(router, `${RECIPE_HOME_PATH}?customResult=${data.id}`);
          }
        },
        onError: (error) => {
          if (!mountedRef.current || attemptRef.current !== attempt) return;
          abortControllerRef.current = null;
          activeRef.current = false;
          setIsGenerating(false);
          setGenerationError(error);
          trackErrorShown(error);
          toast.show({ variant: "error", message: getErrorMessage(error) });
        },
      },
    );
  };

  const handleSubmit = () => {
    if (!live || activeRef.current) return;

    // 안 고른 옵션(null)과 빈 배열은 보내지 않는다. id·코드·인원수만 보낸다(자유 입력 없음)
    const body: GenerateRecipeVariables["body"] = { mode: "CUSTOM", servings };
    // 고른 줄의 대표 id만 보낸다(요청 상한 100 = 고른 줄 수). 묶인 줄(#614)은 서버가 원본 전부로 펼쳐 양 전체를 AI에 넘긴다
    if (selectedIngredientIds.length > 0) {
      body.ingredientIds = selectedIngredientIds;
    }
    if (options.taste) body.taste = options.taste;
    if (options.cookTime) body.cookTime = options.cookTime;
    if (options.tool) body.tool = options.tool;
    if (options.method) body.method = options.method;
    if (options.cuisine) body.cuisine = options.cuisine;
    // 내 설정 알레르기는 서버가 항상 합집합으로 제외하므로 커스텀에서 추가한 코드만 보낸다
    if (extraAllergens.length > 0) body.allergenCodes = extraAllergens;

    const request: GenerationRequest = {
      body,
      servings,
      optionCount: OPTION_SHEETS.filter(({ key }) => options[key] !== null).length,
    };
    setLastRequest(request);
    startGeneration(request);
  };

  /** 생성 화면에서 폼으로 돌아온다. 입력값은 그대로 두고, 진행 중인 요청은 취소해 바로 다시 시도할 수 있게 한다 */
  const leaveGeneration = () => {
    attemptRef.current += 1;
    abortControllerRef.current?.abort();
    abortControllerRef.current = null;
    activeRef.current = false;
    generateMutation.reset();
    setIsGenerating(false);
    setGenerationError(null);
  };

  /** 재료 부족 화면에서 재료 보충을 켠 뒤(API 6) 마지막 생성 요청을 그대로 다시 보낸다 */
  const enableSupplementAndRetry = () => {
    if (!lastRequest || updateProfileMutation.isPending) return;
    updateProfileMutation.mutate(
      { recipeSupplementEnabled: true },
      {
        onSuccess: () => {
          // 설정 화면(SettingContainer)과 같은 값을 바꾸므로 E14 setting_changed 지표를 동일하게 남긴다
          track("setting_changed", {
            setting_key: "recipe_supplement",
            new_value_bool: true,
          });
          if (!mountedRef.current) return;
          startGeneration(lastRequest, true);
        },
        onError: (error) => {
          if (!mountedRef.current) return;
          toast.show({ variant: "error", message: getErrorMessage(error) });
        },
      },
    );
  };

  // 재료 보충이 꺼져 있으면 양념 제외 주재료가 2개 이상 있어야 한다(서버 NO_INGREDIENTS 기준).
  // 생성 요청과 같게, 고른 재료가 없으면 고를 수 있는 냉장고 재료 전체를 센다.
  // 서버처럼 이름으로 센다: 같은 재료가 소비기한이 달라 두 줄이어도 재료 하나다(#614)
  const sourceIngredients =
    selectedIngredients.length > 0 ? selectedIngredients : pickableIngredients;
  const mainIngredientCount = new Set(
    sourceIngredients.filter((item) => item.categoryCode !== "SEASONING").map((item) => item.name),
  ).size;
  const showSupplementNotice =
    defaults.recipeSupplementEnabled === false && mainIngredientCount < 2;

  const isGeneratingActive = live && isGenerating;
  const hasGenerationError = live && generationError !== null;
  const showStatus = isGeneratingActive || hasGenerationError;

  return (
    <>
      {showStatus && (
        <RecipeGenerationStatus
          status={hasGenerationError ? "error" : "loading"}
          error={generationError}
          onRetry={lastRequest ? () => startGeneration(lastRequest) : undefined}
          onEnableSupplementAndRetry={lastRequest ? enableSupplementAndRetry : undefined}
          isEnablingSupplement={updateProfileMutation.isPending}
          onBack={leaveGeneration}
          isPremium={isPremium}
        />
      )}

      {/* 생성 중·실패 화면에서도 입력값이 남도록 폼은 지우지 않고 숨긴다 */}
      <div hidden={showStatus} className={styles.form}>
        <SubHeader title="커스텀 레시피" backHref="/user/recipe/saved-recipes" />
        <main className={styles.main}>
          <div className={styles.card}>
            <SettingRow
              label="식사 인원"
              isRequired
              className={styles.stepperRow}
              control={() => (
                <Stepper
                  label="식사 인원"
                  value={servings}
                  min={SERVINGS_MIN}
                  max={SERVINGS_MAX}
                  formatValue={(value) => `${value}인`}
                  onChange={setServings}
                />
              )}
            />
            <SettingRow
              label="재료 선택"
              value={ingredientsLabel}
              onClick={() => setPanel("ingredients")}
              className={styles.row}
            />
            {OPTION_SHEETS.map(({ key, title, options: choices }) => (
              <SettingRow
                key={key}
                label={title}
                value={choices.find((choice) => choice.value === options[key])?.label}
                onClick={() => setPanel(key)}
                className={styles.row}
              />
            ))}
            <SettingRow
              label="알레르기 재료"
              value={allergensLabel}
              onClick={() => setPanel("allergens")}
              className={styles.row}
            />
          </div>
          <InfoBox className={styles.info}>
            정보가 구체적일수록 AI가 남은 용량에 딱 맞는 계량법과 재료 상태에 가장 어울리는 맞춤형
            조리법을 만들어 드려요
          </InfoBox>
          {showSupplementNotice && (
            <InfoBox className={styles.info}>
              재료 보충이 꺼져 있어 양념 제외 주재료가 2개 이상 필요해요. 재료를 더 고르거나
              설정에서 재료 보충을 켜 주세요.
            </InfoBox>
          )}
        </main>

        <BottomBar>
          <Button onClick={handleSubmit} disabled={isGeneratingActive}>
            레시피 생성
          </Button>
        </BottomBar>

        {/* 피그마 원하는 맛·조리 시간·조리 도구·조리 방식·요리 유형: 하나 고르기, 고르기 전에는 확인이 꺼짐 */}
        {OPTION_SHEETS.map(({ key, title, options: choices }) => (
          <SelectSheet<string>
            key={key}
            isOpen={panel === key}
            onClose={closePanel}
            title={title}
            options={choices}
            defaultValues={options[key] ? [options[key]] : []}
            onConfirm={([value]) => {
              setOptions((prev) => ({ ...prev, [key]: value ?? null }));
              closePanel();
            }}
          />
        ))}

        <IngredientPickerDrawer
          isOpen={panel === "ingredients"}
          onClose={closePanel}
          ingredients={defaults.ingredients}
          defaultIds={selectedIngredientIds}
          onConfirm={(ids) => {
            setIngredientIds(ids);
            // 다시 고른 재료를 바구니에도 남겨, 이 화면을 나갔다 와도 그대로 고른 상태로 둔다
            if (live) setCustomBasket(ids);
            closePanel();
          }}
        />
        <AllergenDrawer
          isOpen={panel === "allergens"}
          onClose={closePanel}
          defaultCodes={extraAllergens}
          lockedCodes={myAllergens}
          onConfirm={(codes) => {
            setExtraAllergens(codes);
            closePanel();
          }}
        />
      </div>

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} aria-live="polite">
        {toast.value && (
          <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value.message}
          </Toast>
        )}
      </div>
    </>
  );
}
