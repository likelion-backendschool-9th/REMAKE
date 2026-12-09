"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";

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
import { useTimedToast } from "@/hooks/useTimedToast";
import { isApiError } from "@/lib/api/client";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import {
  describeIngredient,
  type IngredientDetail,
  type IngredientDraft,
  isDraftComplete,
  isUnitChangedError,
  toDraft,
  UNIT_CHANGED_CHECK_MESSAGE,
  UNIT_CHANGED_REENTER_MESSAGE,
} from "@/lib/ingredient-form";
import { getIngredientImage } from "@/lib/ingredients";
import { replaceBack } from "@/lib/nav-transition";
import {
  fetchIngredientDetail,
  useDeleteIngredientMutation,
  useFreshIngredientUnitResolver,
  useIngredientQuery,
  useIngredientUnitResolver,
  useUpdateIngredientMutation,
} from "@/lib/queries/ingredients";

import { useUnitRecheck } from "../../../../_hooks/useUnitRecheck";
import {
  changesUnitSource,
  type EditedBody,
  editedFields,
  REMAINING_ONLY_MESSAGE,
  toIngredientDetail,
  toUpdateBody,
  withConfirmedUnit,
} from "../../_lib/update-body";

import styles from "./EditIngredientContainer.module.css";

const LIST_PATH = "/user/fridge/ingredients";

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
 */
export function EditIngredientContainer({
  live = false,
  ingredientId = null,
  ingredient: previewIngredient,
  ...rest
}: EditIngredientContainerProps) {
  const router = useRouter();
  const query = useIngredientQuery(ingredientId ?? 0, { enabled: live && ingredientId !== null });
  const ingredient =
    live && query.data ? toIngredientDetail(query.data) : live ? undefined : previewIngredient;

  if (live && (ingredientId === null || (query.isError && !query.data))) {
    const isNotFound =
      ingredientId === null || (isApiError(query.error) && query.error.status === 404);
    return (
      <>
        <SubHeader title="재료 수정" backHref="/user/fridge/ingredients" />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="재료를 불러오지 못했어요"
            description={
              isNotFound
                ? getErrorMessageByCode("INGREDIENT_NOT_FOUND")
                : getErrorMessage(query.error)
            }
            action={
              <div className={styles.stateActions}>
                {!isNotFound && <Button onClick={() => void query.refetch()}>다시 시도</Button>}
                <TextButton tone="neutral" onClick={() => replaceBack(router, LIST_PATH)}>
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
      unitFollowsName={query.data?.unitFollowsName}
      amountEditable={query.data?.amountEditable}
      groupSize={query.data?.ingredientIds.length}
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
  const router = useRouter();
  const grouped = groupSize > 1;
  const [draft, setDraft] = useState(() => initialDraft ?? toDraft(ingredient));
  const [isDeleteOpen, setIsDeleteOpen] = useState(initialDeleteOpen);
  // 단위 규칙(API 13 unitFollowsName). 단위 변경으로 거절되면 다시 받은 값으로 바꾼다(#607)
  const [followsName, setFollowsName] = useState(unitFollowsName);
  // 기록이 있는 재료의 남은 양 상한(#609). 남은 양보다 크게 고쳐 거절되면 다시 받은 값으로 바꾼다.
  // 화면을 연 뒤 다른 기기에서 기록이 생기면 처음 받은 amountEditable(true)이 틀리므로 그것도 다시 받은 값으로 바꾼다
  const [remainingMax, setRemainingMax] = useState(ingredient.amount);
  const [amountLocked, setAmountLocked] = useState(amountEditable === false);
  const unitRecheck = useUnitRecheck(setDraft);
  const toast = useTimedToast<string>();
  const updateMutation = useUpdateIngredientMutation(ingredient.id);
  const deleteMutation = useDeleteIngredientMutation(ingredient.id);
  const resolveUnit = useIngredientUnitResolver();
  const resolveFreshUnit = useFreshIngredientUnitResolver();

  // 보낼 값(바뀐 필드만)이 있을 때만 저장할 수 있다. 단위만 다르거나 이름이 앞뒤 공백만 다르면 보낼 것이 없어 끈다(빈 PATCH 방지)
  const body = toUpdateBody(draft, ingredient);
  const canSubmit =
    isDraftComplete(draft) &&
    Object.keys(body).length > 0 &&
    !updateMutation.isPending &&
    !deleteMutation.isPending;

  const showError = (error: unknown, fallback?: string) => {
    trackErrorShown(error);
    toast.show(fallback ?? getErrorMessage(error));
  };

  // 화면을 연 뒤 사전 단위가 바뀌었거나 다른 기기에서 이름이 바뀌어 거절됨(#607). 서버는 아무것도 바꾸지 않았다.
  // 서버는 단위를 저장 시점의 재료로 정하므로 처음 받은 unitFollowsName을 믿지 않고, 재료(API 13)와 단위(API 14)를 함께 다시 받는다.
  // 재료는 캐시를 거치지 않고 받아, 입력과 견주는 기준(처음 받은 값)은 그대로 둔다(다른 기기의 변경을 덮어쓰지 않음).
  // 이름·카테고리를 바꾸고 unitFollowsName이 true면 서버가 새 이름으로 단위를 다시 정하므로 API 14 단위, 아니면 지금 단위를 쓴다.
  // 단위가 바뀌었고 수량을 고칠 수 있으면(사용·폐기 기록 없음) 수량을 비워 다시 입력받는다: 2단이 2g이 되는 일을 막는다.
  // 기록이 있으면 단위가 바뀌어도 숫자는 그대로 두고 확인만 부탁한다. 처음 저장된 단위로 돌아왔고 수량을 손대지 않았으면 비우지 않는다
  const recheckUnit = (sent: IngredientDraft, sentBody: EditedBody) =>
    unitRecheck.recheck(sent, async () => {
      const [detail, fresh] = await Promise.all([
        fetchIngredientDetail(ingredient.id),
        resolveFreshUnit(sent.name.trim(), sent.categoryCode).then(
          ({ unit }) => ({ unit }),
          (error: unknown) => ({ error }),
        ),
      ]);
      setFollowsName(detail.unitFollowsName);
      let unit = detail.unit;
      if (detail.unitFollowsName && changesUnitSource(sentBody)) {
        if ("error" in fresh) throw fresh.error;
        unit = fresh.unit;
      }
      // 처음 저장된 단위로 돌아왔고 수량을 손대지 않았으면 그 숫자는 원래 뜻 그대로라 남긴다(예: 2팩 → 2ml로 보였다가 다시 2팩)
      const backToSaved = unit === ingredient.unit && sent.amount === ingredient.amount;
      return { unit, clearAmount: unit !== sent.unit && detail.amountEditable && !backToSaved };
    });

  const handleSubmit = () => {
    if (!live || !canSubmit) return;
    const sent = draft;
    updateMutation.mutate(withConfirmedUnit(body, draft.unit), {
      onSuccess: () => {
        // E23: 바꾼 값마다 한 건
        for (const edit_field of editedFields(body)) track("ingredient_edited", { edit_field });
        replaceBack(router, LIST_PATH);
      },
      onError: (error) => {
        if (isUnitChangedError(error)) {
          trackErrorShown(error);
          recheckUnit(sent, body).then(
            ({ clearAmount }) =>
              toast.show(clearAmount ? UNIT_CHANGED_REENTER_MESSAGE : UNIT_CHANGED_CHECK_MESSAGE),
            (lookupError: unknown) => showError(lookupError),
          );
          return;
        }
        // 기록이 있는 재료의 남은 양을 지금보다 크게 고치면 INVALID_INPUT + fieldErrors.amount로 거절된다(#609).
        // 다른 기기에서 그 사이 사용·폐기해 남은 양이 줄어든 경우다(화면은 처음 받은 양을 넘지 못하게 막는다)
        const remainingExceeded =
          body.amount !== undefined &&
          isApiError(error) &&
          error.code === "INVALID_INPUT" &&
          error.fieldErrors.some((fieldError) => fieldError.field === "amount");
        showError(error, remainingExceeded ? REMAINING_ONLY_MESSAGE : undefined);
        if (remainingExceeded) refreshRemaining();
      },
    });
  };

  // 남은 양(API 13)만 캐시를 거치지 않고 다시 받아 상한을 낮추고, 입력이 그보다 크면 지금 남은 양으로 맞춘다.
  // 입력과 견주는 기준(처음 받은 값)은 그대로 둔다(다른 기기의 이름·소비기한 변경을 덮어쓰지 않음, #607과 같은 방식).
  // 다시 받지 못하면(삭제됐거나 네트워크 오류) 상한을 그대로 두고, 안내는 위에서 이미 했다
  const refreshRemaining = () => {
    fetchIngredientDetail(ingredient.id).then(
      (detail) => {
        setAmountLocked(!detail.amountEditable);
        setRemainingMax(detail.amount);
        setDraft((current) =>
          current.amount > detail.amount ? { ...current, amount: detail.amount } : current,
        );
      },
      () => undefined,
    );
  };

  const handleDelete = () => {
    // 다른 화면으로 가기 전에 먼저 닫는다(blueprint §7.1)
    setIsDeleteOpen(false);
    if (!live) {
      replaceBack(router, LIST_PATH);
      return;
    }
    deleteMutation.mutate(undefined, {
      onSuccess: () => {
        track("ingredient_deleted", { category_code: ingredient.categoryCode });
        replaceBack(router, LIST_PATH);
      },
      onError: (error) => showError(error),
    });
  };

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
            onClick={() => setIsDeleteOpen(true)}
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
          disabled={unitRecheck.isRechecking}
          aria-busy={unitRecheck.isRechecking || undefined}
        >
          <IngredientForm
            draft={draft}
            onChange={setDraft}
            initialSheet={initialSheet}
            resolveUnit={live ? resolveUnit : undefined}
            keepUnit={live && followsName === false}
            amountMax={amountLocked ? remainingMax : undefined}
            hidePrice={grouped}
            onUnitError={(error) => showError(error)}
            waitForUnitOnName
            fillAmountOnUnit={false}
            info="edit"
          />
        </fieldset>
      </main>
      <BottomBar>
        <Button disabled={!canSubmit} onClick={handleSubmit}>
          재료 수정
        </Button>
      </BottomBar>

      {/* 삭제 확인 모달은 피그마에 아직 없다(domain-rules 2 "screen pending"). 문구는 다른 확인 모달처럼 설명 뒤 질문(#206 리뷰) */}
      <ConfirmModal
        isOpen={isDeleteOpen}
        onClose={() => setIsDeleteOpen(false)}
        onConfirm={handleDelete}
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
