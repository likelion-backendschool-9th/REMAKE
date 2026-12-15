"use client";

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

import { RecipeGenerationStatus } from "../../../../_components/RecipeGenerationStatus/RecipeGenerationStatus";
import { type CustomRecipeDefaults, SERVINGS_MAX, SERVINGS_MIN } from "../../_lib/custom-recipe";
import { AllergenDrawer } from "../AllergenDrawer/AllergenDrawer";
import { IngredientPickerDrawer } from "../IngredientPickerDrawer/IngredientPickerDrawer";
import {
  type CustomRecipeFormOptions,
  OPTION_SHEETS,
  useCustomRecipeDefaults,
  useCustomRecipeForm,
} from "./hook";

import styles from "./customRecipeContainer.module.css";

type CustomRecipeContainerProps = Omit<
  CustomRecipeFormOptions,
  "defaults" | "supplementEnabled" | "isPremium"
> & {
  /** 가구원 수·냉장고 재료. 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  defaults?: CustomRecipeDefaults;
};

/**
 * p4.1.2 커스텀 레시피. 식사 인원(필수, 기본 가구원 수) + 재료(내 냉장고)·맛·시간·도구·방식·유형·알레르기 재료를
 * 고르고 "레시피 생성"(API 28, 하루 횟수 차감). 고르기만 하고 직접 쓰는 칸은 없다(domain-rules 4).
 * 상태: 기본 / 재료 선택 드로워(디세이블·액티브) / 옵션 시트 5개 / 알레르기 재료 드로워.
 * 냉장고 재료 시트에서 "커스텀 재료에 담기"로 담아 둔 재료(lib/custom-recipe-basket)는 지금 냉장고에 있는 것만 미리 고른다.
 * 재료를 다시 고르면 바구니도 같이 바꾸고, 생성에 성공하면 바구니를 비운다.
 */
export function CustomRecipeContainer({
  defaults: previewDefaults,
  live = false,
  ...rest
}: CustomRecipeContainerProps) {
  const { defaults, supplementEnabled, isPremium, loadError } = useCustomRecipeDefaults({
    defaults: previewDefaults,
    live,
  });

  if (defaults) {
    return (
      <CustomRecipeForm
        defaults={defaults}
        live={live}
        supplementEnabled={supplementEnabled}
        isPremium={isPremium}
        {...rest}
      />
    );
  }

  if (loadError) {
    return (
      <>
        <SubHeader title="커스텀 레시피" backHref="/user/recipe/saved-recipes" />
        <main className={styles.main}>
          <ResultState
            variant="error"
            title="정보를 불러오지 못했어요"
            description={loadError.message}
            action={<Button onClick={loadError.retry}>다시 시도</Button>}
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

function CustomRecipeForm(props: CustomRecipeFormOptions) {
  const {
    status,
    generationError,
    retry,
    enableSupplementAndRetry,
    isEnablingSupplement,
    leaveGeneration,
    isPremium,
    servings,
    setServings,
    ingredientsLabel,
    options,
    allergensLabel,
    showSupplementNotice,
    handleSubmit,
    isGeneratingActive,
    panel,
    openPanel,
    closePanel,
    selectOption,
    selectedIngredientIds,
    confirmIngredients,
    extraAllergens,
    myAllergens,
    confirmAllergens,
    toast,
  } = useCustomRecipeForm(props);

  return (
    <>
      {status && (
        <RecipeGenerationStatus
          status={status}
          error={generationError}
          onRetry={retry}
          onEnableSupplementAndRetry={enableSupplementAndRetry}
          isEnablingSupplement={isEnablingSupplement}
          onBack={leaveGeneration}
          isPremium={isPremium}
        />
      )}

      {/* 생성 중·실패 화면에서도 입력값이 남도록 폼은 지우지 않고 숨긴다 */}
      <div hidden={status !== null} className={styles.form}>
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
              onClick={() => openPanel("ingredients")}
              className={styles.row}
            />
            {OPTION_SHEETS.map(({ key, title, options: choices }) => (
              <SettingRow
                key={key}
                label={title}
                value={choices.find((choice) => choice.value === options[key])?.label}
                onClick={() => openPanel(key)}
                className={styles.row}
              />
            ))}
            <SettingRow
              label="알레르기 재료"
              value={allergensLabel}
              onClick={() => openPanel("allergens")}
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
            onConfirm={([value]) => selectOption(key, value ?? null)}
          />
        ))}

        <IngredientPickerDrawer
          isOpen={panel === "ingredients"}
          onClose={closePanel}
          ingredients={props.defaults.ingredients}
          defaultIds={selectedIngredientIds}
          onConfirm={confirmIngredients}
        />
        <AllergenDrawer
          isOpen={panel === "allergens"}
          onClose={closePanel}
          defaultCodes={extraAllergens}
          lockedCodes={myAllergens}
          onConfirm={confirmAllergens}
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
