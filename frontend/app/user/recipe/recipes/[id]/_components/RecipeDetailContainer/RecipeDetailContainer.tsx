"use client";

import dynamic from "next/dynamic";

import { MenuDotsVerticalIcon } from "@solar-icons/react/bold";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { IconButton } from "@/components/IconButton/IconButton";
import { ResultState } from "@/components/ResultState/ResultState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";
import { reloadOnImportError } from "@/lib/lazy-import";

import { ReadingIndicator } from "../../../../_components/ReadingIndicator/ReadingIndicator";
import { RecipeBody } from "../../../../_components/RecipeBody/RecipeBody";
import { RECIPE_HOME_PATH } from "../../../../_lib/recipe";
import {
  type MenuAction,
  type RecipeDetailContainerOptions,
  useRecipeDetailContainer,
} from "./hook";

import styles from "./recipeDetailContainer.module.css";

const RecipeShareCoachSheet = dynamic(
  reloadOnImportError(() =>
    import("../RecipeShareCoachSheet/RecipeShareCoachSheet").then(
      (mod) => mod.RecipeShareCoachSheet,
    ),
  ),
  { ssr: false },
);

type RecipeDetailContainerProps = RecipeDetailContainerOptions & {
  /** ⋮ 시트에서 미리 골라 둘 항목. 미리보기용(피그마 케밥 클릭-액티브) */
  initialMenuAction?: MenuAction;
};

/**
 * p4.1.1 레시피 상세. 서브 헤더(← 제목 ⋮), 재료 준비, 만드는 방법(재생하기), Tips!, 아래 "요리 완료"(→ 재료 차감 p4.1.1.2).
 * ⋮: "삭제하기"(내 저장 목록에서만 빠짐, API 35) / "공유하기"(→ 공유 작성 p4.1.1.1, 이번 주에 공유했으면 막음).
 * 상태: 기본 / 케밥 클릭-디세이블·액티브 / 레시피 재생 / 스켈레톤(실제 라우트 처음 상태) / 잘못된 주소·불러오기 실패.
 */
export function RecipeDetailContainer({
  initialMenuAction,
  ...options
}: RecipeDetailContainerProps) {
  // ref는 따로 꺼낸다. 한 객체로 받으면 react-hooks/refs가 렌더 중 ref 접근으로 본다
  const {
    menuRef,
    loadError,
    goRecipeHome,
    recipe,
    isMenuOpen,
    openMenu,
    closeMenu,
    handleMenuConfirm,
    isUnsaving,
    playingStepNo,
    isPlaying,
    handlePlay,
    handlePlayFrom,
    stopReading,
    goCook,
    hasOpenedCoach,
    coaching,
    closeCoach,
    coachDisplayed,
    toast,
  } = useRecipeDetailContainer(options);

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
        right={
          <span ref={menuRef} className={styles.menuAnchor}>
            <IconButton
              icon={<MenuDotsVerticalIcon />}
              iconSize={16}
              label="더 보기"
              aria-haspopup="dialog"
              disabled={!recipe || isUnsaving}
              onClick={openMenu}
            />
          </span>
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
        <BottomBar className={styles.bottom}>
          {/* 요리 완료 → 재료 차감(p4.1.1.2) */}
          <Button disabled={!recipe || isUnsaving} onClick={goCook}>
            요리 완료
          </Button>
        </BottomBar>
      )}

      {recipe && (
        <SelectSheet<MenuAction>
          isOpen={isMenuOpen}
          onClose={closeMenu}
          title={recipe.title}
          truncateTitle
          options={[
            { value: "DELETE", label: "삭제하기", disabled: !recipe.saved },
            { value: "SHARE", label: "공유하기", disabled: !recipe.shareable },
          ]}
          defaultValues={initialMenuAction ? [initialMenuAction] : []}
          onConfirm={handleMenuConfirm}
          notice={
            !recipe.shareable
              ? "직접 만든 레시피만 공유할 수 있어요. 이번 주 공유 글이 남아 있으면 다시 공유할 수 없어요."
              : undefined
          }
        />
      )}

      {hasOpenedCoach && recipe && (
        <RecipeShareCoachSheet
          isOpen={coaching}
          onClose={closeCoach}
          title={recipe.title}
          menuRef={menuRef}
          onDisplayed={coachDisplayed}
        />
      )}

      <div className={styles.toastArea} aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </>
  );
}
