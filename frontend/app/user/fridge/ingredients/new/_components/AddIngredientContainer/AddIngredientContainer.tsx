"use client";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { IngredientForm, type IngredientSheet } from "@/components/IngredientForm/IngredientForm";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { Toast } from "@/components/Toast/Toast";
import { EMPTY_DRAFT, type IngredientDraft } from "@/lib/ingredient-form";

import { useAddIngredientContainer } from "./hook";

import styles from "./addIngredientContainer.module.css";

type AddIngredientContainerProps = {
  /** 실제 화면(/user/fridge/ingredients/new)에서 켠다. 켜면 단위 조회(API 14)·저장(API 15)을 서버로 하고, 꺼 두면 예시 단위만 쓴다(미리보기) */
  live?: boolean;
  /** 처음 값. 미리보기용, 기본 빈 값(피그마 p2.2-재료 추가) */
  initialDraft?: IngredientDraft;
  /** 처음부터 열어 둘 값 시트. 실제 화면은 재료명 시트로 들어온다(page.tsx) */
  initialSheet?: IngredientSheet | null;
};

/**
 * p2.2 재료 추가. 가격을 뺀 값을 모두 채우면 "재료 추가" 버튼이 켜진다.
 * 재료명 시트를 연 채로 들어온다. 재료명을 확인하면 서버가 정한 단위(API 14)를 받을 때까지 시트 버튼이 로딩이고,
 * 받으면 시트가 닫히고 수량 시트에서 수량을 쓸 수 있다(수량은 빈 칸으로 시작). 카테고리를 바꿔도 단위를 다시 받고, 저장하면(API 15) 냉장고로 돌아간다.
 * 상태: 빈 값(버튼 꺼짐) / 모두 채움 / 값 시트(재료명·카테고리·보관 위치·소비 기한·가격) / 저장 중(버튼 꺼짐) / 저장·단위 조회 실패 토스트.
 * 화면을 연 뒤 사전 단위가 바뀌어 저장이 거절되면(#607) 단위를 다시 받아 바꾸고(받는 동안 입력을 막음), 단위가 바뀌었으면 수량을 비워
 * 다시 입력하라고 알린다. 다른 입력은 그대로다.
 * 떠난 화면은 지워지지 않고 숨겨진 채 입력이 남는다(cacheComponents의 Activity). 그래서 저장에 성공한 뒤에만
 * 화면이 숨겨질 때 입력을 처음 값으로 되돌린다(#589). 저장하지 않고 나갔다 오면 쓰던 입력은 그대로 둔다.
 * 상태와 동작은 ./hook.ts(useAddIngredientContainer), 요청은 ./api.ts에 있다.
 */
export function AddIngredientContainer({
  live = false,
  initialDraft = EMPTY_DRAFT,
  initialSheet = null,
}: AddIngredientContainerProps) {
  const add = useAddIngredientContainer({ live, initialDraft });
  const { toast } = add;

  return (
    <>
      <SubHeader title="재료 추가" backHref="/user/fridge/ingredients" />
      <main className={styles.main}>
        {/* 단위를 다시 받는 동안은 입력을 막는다(#607 리뷰) */}
        <fieldset
          className={styles.fieldset}
          disabled={add.isRechecking}
          aria-busy={add.isRechecking || undefined}
        >
          <IngredientForm
            key={add.formKey}
            draft={add.draft}
            onChange={add.changeDraft}
            initialSheet={initialSheet}
            resolveUnit={live ? add.resolveUnit : undefined}
            onUnitError={add.handleUnitError}
            waitForUnitOnName
            fillAmountOnUnit={false}
            unitChoice
          />
        </fieldset>
      </main>
      <BottomBar>
        <Button disabled={!add.canSubmit} onClick={add.handleSubmit}>
          재료 추가
        </Button>
      </BottomBar>

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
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
