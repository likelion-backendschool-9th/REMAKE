"use client";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { IconButton } from "@/components/IconButton/IconButton";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";

import { RecipeGenerationStatus } from "../../../../../_components/RecipeGenerationStatus/RecipeGenerationStatus";
import { ReadingIndicator } from "../../../../_components/ReadingIndicator/ReadingIndicator";
import { RecipeBody } from "../../../../_components/RecipeBody/RecipeBody";
import { RecipeQuotaSnackbar } from "../../../../_components/RecipeQuotaSnackbar/RecipeQuotaSnackbar";
import { RECIPE_HOME_PATH } from "../../../../_lib/recipe";
import { BookmarkIcon } from "../BookmarkIcon/BookmarkIcon";
import {
  type RecipeResultContainerOptions,
  type ResultToast,
  type UnsavedAction,
  useRecipeResultContainer,
} from "./hook";

import styles from "./recipeResultContainer.module.css";

const UNSAVED_MODAL_MESSAGE: Record<UnsavedAction, string> = {
  cook: "저장하지 않은 레시피예요. 저장하고 요리 완료로 넘어갈까요?",
  regenerate: "저장하지 않은 레시피예요. 저장하고 새 레시피를 받을까요?",
};

/**
 * p4.1.3 레시피 생성 결과. 서브 헤더(← 제목 + 저장 북마크), 재료 준비, 만드는 방법, Tips!,
 * 아래 "요리 완료"와 그 밑 "레시피 다시 받기 N회"(같은 조건으로 새로, 하루 횟수 차감, 늘 누를 수 있고 흐린 글자로만 보임).
 * 만든 레시피는 저장하기 전까지 목록에 안 보인다. 북마크로 저장하면 보충 재료가 장바구니로 간다(domain-rules 4).
 * 저장하지 않은 상태로 요리 완료·다시 받기를 누르면 저장 확인 모달을 띄워 실수로 레시피가 휘발되는 일을 막는다.
 * 상태: 레시피 생성(저장 전) / 레시피 저장(저장 후) / 다시 받는 중·실패·횟수 소진(RecipeGenerationStatus) /
 * 잘못된 주소·불러오기 실패. 북마크는 lucide 모양(피그마 5780-3817), 저장 후 선과 속 모두 brand/primary.
 * 횟수가 0이어도 다시 받기를 누를 수 있다. 서버가 429 GENERATION_LIMIT_EXCEEDED로 막으면 소진 화면을 보인다.
 */
export function RecipeResultContainer(props: RecipeResultContainerOptions) {
  const {
    regenerateStatus,
    regenerateError,
    startRegenerate,
    leaveRegenerate,
    isPremium,
    loadError,
    goRecipeHome,
    recipe,
    saved,
    isSavePending,
    handleToggleSave,
    playingStepNo,
    isPlaying,
    handlePlay,
    handlePlayFrom,
    stopReading,
    handleCookClick,
    handleRegenerateClick,
    regenerateLabel,
    isRegeneratingActive,
    unsavedAction,
    closeUnsavedModal,
    handleProceedWithoutSaving,
    handleSaveAndProceed,
    toast,
    quotaSnackbar,
  } = useRecipeResultContainer(props);

  if (regenerateStatus) {
    return (
      <>
        <RecipeGenerationStatus
          status={regenerateStatus}
          headerTitle="레시피 다시 받기"
          error={regenerateError}
          onRetry={startRegenerate}
          onBack={leaveRegenerate}
          backLabel="기존 레시피로 돌아가기"
          isPremium={isPremium}
        />
        <ToastArea toast={toast.value} isLeaving={toast.isLeaving} onLeft={toast.remove} />
      </>
    );
  }

  if (loadError) {
    return (
      <>
        <SubHeader backHref={RECIPE_HOME_PATH} />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="레시피를 불러오지 못했어요"
            description={loadError.message}
            action={
              <div className={styles.stateActions}>
                {loadError.retry && <Button onClick={loadError.retry}>다시 시도</Button>}
                <TextButton tone="neutral" onClick={goRecipeHome}>
                  레시피 홈으로
                </TextButton>
              </div>
            }
          />
        </main>
      </>
    );
  }

  return (
    <>
      <SubHeader
        title={recipe?.title}
        isTitleLoading={!recipe}
        backHref={RECIPE_HOME_PATH}
        right={
          <IconButton
            icon={<BookmarkIcon filled={saved} />}
            label="레시피 저장"
            aria-pressed={saved}
            disabled={!recipe || isSavePending}
            onClick={handleToggleSave}
            className={styles.bookmark}
          />
        }
      />

      <main className={styles.main}>
        <RecipeBody
          recipe={recipe}
          playingStepNo={playingStepNo}
          onPlay={handlePlay}
          onPlayFrom={handlePlayFrom}
          onStop={stopReading}
        />
      </main>

      {isPlaying ? (
        <ReadingIndicator onStop={stopReading} />
      ) : (
        <BottomBar>
          <div className={styles.actions}>
            <Button disabled={!recipe} onClick={handleCookClick}>
              요리 완료
            </Button>
            {/* 다시 받기: "요리 완료" 아래 흐린 글자 버튼(피그마 11/27). 횟수가 0이어도 누를 수 있고(domain-rules 4),
                0이면 로딩 없이 횟수 소진 스낵바를 띄운다. 누르면 API 29로 같은 조건의 새 레시피를 받아 새 결과 주소로 간다 */}
            <button
              type="button"
              className={styles.regenerate}
              disabled={!recipe || isRegeneratingActive}
              onClick={handleRegenerateClick}
            >
              {regenerateLabel}
            </button>
          </div>
        </BottomBar>
      )}

      <ConfirmModal
        isOpen={unsavedAction !== null}
        onClose={closeUnsavedModal}
        onCancel={handleProceedWithoutSaving}
        onConfirm={handleSaveAndProceed}
        title="레시피를 저장할까요?"
        message={unsavedAction ? UNSAVED_MODAL_MESSAGE[unsavedAction] : ""}
        cancelLabel="저장 안 하고 계속"
        confirmLabel="저장하고 계속"
        isPending={isSavePending}
      />

      <ToastArea toast={toast.value} isLeaving={toast.isLeaving} onLeft={toast.remove} />
      {/* 마지막 횟수를 썼을 때 스낵바: 토스트와 같은 자리(아래 버튼 위) */}
      <RecipeQuotaSnackbar
        snackbar={quotaSnackbar}
        isPremium={isPremium}
        className={styles.toastArea}
      />
    </>
  );
}

/** 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */
function ToastArea({
  toast,
  isLeaving,
  onLeft,
}: {
  toast: ResultToast | null;
  isLeaving: boolean;
  onLeft: () => void;
}) {
  return (
    <div className={styles.toastArea} aria-live="polite">
      {toast && (
        <Toast variant={toast.variant} isLeaving={isLeaving} onLeft={onLeft}>
          {toast.message}
        </Toast>
      )}
    </div>
  );
}
