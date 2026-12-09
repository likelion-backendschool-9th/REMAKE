"use client";

import { AltArrowRightIcon } from "@solar-icons/react/linear";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { Checkbox } from "@/components/Checkbox/Checkbox";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { IconButton } from "@/components/IconButton/IconButton";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { ResultState } from "@/components/ResultState/ResultState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";

import { RECIPE_HOME_PATH } from "../../../../../_lib/recipe";
import { formatCookAmount } from "../../_lib/cook";
import { CookAmountSheet } from "../CookAmountSheet/CookAmountSheet";
import { type CookContainerOptions, useCookContainer } from "./hook";

import styles from "./cookContainer.module.css";

/**
 * p4.1.1.2 레시피 사용 후 재료 차감. "총 N개의 재료를 차감해 주세요", 내가 가진 레시피 재료를 체크하고
 * ">"로 뺄 양을 고친 뒤 "N개의 재료 차감하기"(N = 체크한 수, API 32). 물·꼬집·약간은 서버가 빼고 준다(domain-rules 4).
 * 처음에는 모두 체크한다. 레시피대로 요리를 마치고 오는 화면이라 레시피 재료를 냉장고에서 썼다고 보고,
 * 쓰지 않은 재료만 사용자가 해제한다. 모두 해제하면 버튼이 "요리 완료"가 된다(API 32는 빈 items를 차감 없는 요리 완료로 받음).
 * ">"를 누르면 뺄 양 시트(CookAmountSheet)에서 양을 고친다. 고친 양으로 확인하면 그 재료는 체크한다(쓴 재료로 봄).
 * 상태: 기본(모두 체크) / 일부 해제 / 뺄 양 시트 / 스켈레톤(실제 라우트 처음 상태) / 잘못된 주소·불러오기 실패.
 */
export function CookContainer(props: CookContainerOptions) {
  const {
    loadError,
    goRecipeHome,
    preview,
    isChecked,
    isAmountEdited,
    checkedCount,
    amountOf,
    toggle,
    editingItem,
    openAmountSheet,
    closeAmountSheet,
    handleAmountConfirm,
    handleDeduct,
    isPending,
    toast,
  } = useCookContainer(props);

  if (loadError) {
    return (
      <>
        <SubHeader backHref={RECIPE_HOME_PATH} />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="차감할 재료를 불러오지 못했어요"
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
      <SubHeader />
      <main className={styles.main}>
        <div className={styles.heading}>
          {preview ? (
            <h1 className={styles.title}>총 {preview.items.length}개의 재료를 차감해 주세요</h1>
          ) : (
            <Skeleton width="13.75rem" height="1.25rem" />
          )}
          <p className={styles.description}>이번 레시피에 사용된 재료들을 선택해서 제거해 주세요</p>
        </div>

        {preview ? (
          preview.items.length === 0 ? (
            <EmptyState className={styles.empty}>
              냉장고에 차감할 재료가 없어요. 바로 요리 완료를 눌러 주세요
            </EmptyState>
          ) : (
            <ul className={styles.list}>
              {preview.items.map((item) => (
                <li key={item.ingredientId} className={styles.item}>
                  <label className={styles.check}>
                    <Checkbox
                      checked={isChecked(item.ingredientId)}
                      onChange={() => toggle(item.ingredientId)}
                      disabled={isPending}
                      aria-label={item.name}
                    />
                    <IngredientRow
                      name={item.name}
                      imageSrc={item.imageUrl}
                      imageFrame="square"
                      trailing={
                        <span className={styles.amount}>
                          {formatCookAmount({
                            ...item,
                            amount: amountOf(item),
                            approximate:
                              !isAmountEdited(item.ingredientId) && Boolean(item.approximate),
                          })}
                        </span>
                      }
                      className={styles.row}
                    />
                  </label>
                  <IconButton
                    icon={<AltArrowRightIcon />}
                    iconSize={20}
                    label={`${item.name} 차감할 양 바꾸기`}
                    aria-haspopup="dialog"
                    disabled={isPending}
                    onClick={() => openAmountSheet(item.ingredientId)}
                    className={styles.edit}
                  />
                </li>
              ))}
            </ul>
          )
        ) : (
          <div className={styles.skeletons} aria-busy="true">
            <Skeleton width="100%" height="4.125rem" />
            <Skeleton width="100%" height="4.125rem" />
          </div>
        )}
      </main>

      <BottomBar>
        <Button disabled={!preview || isPending} onClick={handleDeduct}>
          {checkedCount > 0 ? `${checkedCount}개의 재료 차감하기` : "요리 완료"}
        </Button>
      </BottomBar>

      <CookAmountSheet
        item={editingItem}
        amount={editingItem ? amountOf(editingItem) : null}
        onClose={closeAmountSheet}
        onConfirm={handleAmountConfirm}
      />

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
