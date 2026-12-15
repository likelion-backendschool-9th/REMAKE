"use client";

import { TrashBinTrashIcon } from "@solar-icons/react/linear";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { IconButton } from "@/components/IconButton/IconButton";
import { IngredientForm, type IngredientSheet } from "@/components/IngredientForm/IngredientForm";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { ResultState } from "@/components/ResultState/ResultState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";
import {
  describeIngredient,
  type IngredientDetail,
  type IngredientDraft,
} from "@/lib/ingredient-form";
import { getIngredientImage } from "@/lib/ingredients";

import { useEditIngredientBody, useEditIngredientContainer } from "./hook";

import styles from "./editIngredientContainer.module.css";

type EditIngredientContainerProps = {
  /** 실제 화면(/user/fridge/ingredients/[id]/edit)에서 켠다. 켜면 재료(API 13)를 서버에서 불러와 수정(API 16)·삭제(API 17)를 서버로 하고, 꺼 두면 아래 값(미리보기)만 쓴다 */
  live?: boolean;
  /** 주소의 재료 id(live). 양의 정수가 아니면 null이고 "재료를 찾을 수 없어요"를 보인다 */
  ingredientId?: number | null;
  /** 저장된 재료(API 13). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  ingredient?: IngredientDetail;
  /** 처음 입력 값. 미리보기용, 기본은 저장된 값 그대로 */
  initialDraft?: IngredientDraft;
  /** 처음부터 열어 둘 값 시트. 미리보기용 */
  initialSheet?: IngredientSheet | null;
  /** 처음부터 삭제 확인 모달을 연다. 미리보기용 */
  initialDeleteOpen?: boolean;
};

/**
 * p2.1 재료 수정. 위에 저장된 값 요약, 아래 입력 카드(재료 추가와 같음), 오른쪽 위 휴지통=삭제.
 * 바뀐 값이 있고 필수 값이 모두 있을 때만 "재료 수정" 버튼이 켜진다(API 16은 바뀐 값만 보냄).
 * 상태: 불러오는 중 / 기본 / 값을 바꿈(피그마 p2.1) / 값 시트 / 삭제 확인 모달.
 * 상태와 동작은 ./hook.ts, 요청은 ./api.ts에 있다.
 */
export function EditIngredientContainer({
  live = false,
  ingredientId = null,
  ingredient: previewIngredient,
  ...rest
}: EditIngredientContainerProps) {
  const { ingredient, loadError, goToList, unitFollowsName, amountEditable, groupSize } =
    useEditIngredientContainer({ live, ingredientId, previewIngredient });

  if (loadError) {
    return (
      <>
        <SubHeader title="재료 수정" backHref="/user/fridge/ingredients" />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="재료를 불러오지 못했어요"
            description={loadError.message}
            action={
              <div className={styles.stateActions}>
                {!loadError.isNotFound && <Button onClick={loadError.retry}>다시 시도</Button>}
                <TextButton tone="neutral" onClick={goToList}>
                  냉장고로
                </TextButton>
              </div>
            }
          />
        </main>
      </>
    );
  }
  if (!ingredient) return <EditIngredientLoading />;
  // 재료가 바뀌면 입력 값을 처음부터 다시 잡는다
  return (
    <EditIngredientBody
      key={ingredient.id}
      ingredient={ingredient}
      live={live}
      unitFollowsName={unitFollowsName}
      amountEditable={amountEditable}
      groupSize={groupSize}
      {...rest}
    />
  );
}

/** 불러오는 중: 요약 줄과 카드 자리만 회색으로, 버튼은 막는다 */
function EditIngredientLoading() {
  return (
    <>
      <SubHeader title="재료 수정" backHref="/user/fridge/ingredients" />
      <main className={styles.main} aria-busy="true">
        <div className={styles.loadingRow}>
          <Skeleton width="3.125rem" height="3.125rem" radius="var(--radius-xs)" />
          <Skeleton width="10rem" height="2.25rem" />
        </div>
        <div className={styles.form}>
          <Skeleton width="100%" height="25rem" radius="var(--radius-lg)" />
        </div>
      </main>
      <BottomBar>
        <Button disabled>재료 수정</Button>
      </BottomBar>
    </>
  );
}

function EditIngredientBody({
  live = false,
  unitFollowsName,
  amountEditable,
  groupSize = 1,
  ingredient,
  initialDraft,
  initialSheet = null,
  initialDeleteOpen = false,
}: EditIngredientContainerProps & {
  ingredient: IngredientDetail;
  /** 지금 단위가 이름·카테고리의 사전 단위와 같은지(API 13). false면 단위를 다시 받지 않고 그대로 둔다 */
  unitFollowsName?: boolean;
  /** 처음 등록량까지 고칠 수 있는지(API 13). false면 사용·폐기 기록이 있어 남은 양을 줄이는 것만 된다(#609) */
  amountEditable?: boolean;
  /**
   * 같은 재료·같은 소비기한으로 묶인 원본 수(API 13 ingredientIds, #614). 2개 이상이면 서버가 묶음 전체를 고치고 지운다.
   * 가격은 넣은 것마다 달라 묶음에서는 고치지 않으므로 가격 행을 숨긴다
   */
  groupSize?: number;
}) {
  const grouped = groupSize > 1;
  const body = useEditIngredientBody({
    live,
    ingredient,
    unitFollowsName,
    amountEditable,
    initialDraft,
    initialDeleteOpen,
  });
  const { toast } = body;

  return (
    <>
      <SubHeader
        title="재료 수정"
        backHref="/user/fridge/ingredients"
        right={
          <IconButton
            icon={<TrashBinTrashIcon strokeWidth={1.8} />}
            iconSize={20}
            label="재료 삭제"
            onClick={body.openDelete}
          />
        }
      />
      <main className={styles.main}>
        <IngredientRow
          name={ingredient.name}
          imageSrc={getIngredientImage(ingredient.categoryCode, ingredient.imageUrl)}
          imageFrame="square"
          description={describeIngredient(ingredient)}
          className={styles.summary}
        />
        {grouped && (
          <p className={styles.groupNote}>
            같은 소비기한으로 {groupSize}번 넣은 재료를 함께 고쳐요. 가격은 넣은 것마다 달라 여기서
            고칠 수 없어요.
          </p>
        )}
        {/* 단위를 다시 받는 동안은 입력을 막는다(#607 리뷰) */}
        <fieldset
          className={styles.form}
          disabled={body.isRechecking}
          aria-busy={body.isRechecking || undefined}
        >
          <IngredientForm
            draft={body.draft}
            onChange={body.setDraft}
            initialSheet={initialSheet}
            resolveUnit={live ? body.resolveUnit : undefined}
            keepUnit={live && body.followsName === false}
            amountMax={body.amountMax}
            hidePrice={grouped}
            onUnitError={(error) => body.showError(error)}
            waitForUnitOnName
            fillAmountOnUnit={false}
            info="edit"
          />
        </fieldset>
      </main>
      <BottomBar>
        <Button disabled={!body.canSubmit} onClick={body.handleSubmit}>
          재료 수정
        </Button>
      </BottomBar>

      {/* 삭제 확인 모달은 피그마에 아직 없다(domain-rules 2 "screen pending"). 문구는 다른 확인 모달처럼 설명 뒤 질문(#206 리뷰) */}
      <ConfirmModal
        isOpen={body.isDeleteOpen}
        onClose={body.closeDelete}
        onConfirm={body.handleDelete}
        title="재료 삭제"
        message={
          grouped
            ? `삭제한 재료는 되돌릴 수 없어요. 같은 소비기한으로 넣은 ${ingredient.name} ${groupSize}개를 모두 냉장고에서 삭제할까요?`
            : `삭제한 재료는 되돌릴 수 없어요. ${ingredient.name}을(를) 냉장고에서 삭제할까요?`
        }
        confirmLabel="삭제"
        tone="danger"
      />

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
