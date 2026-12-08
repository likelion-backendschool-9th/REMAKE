"use client";

import { type RefObject, useId } from "react";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { OptionItem } from "@/components/OptionItem/OptionItem";

import { RecipeShareCoach } from "../RecipeShareCoach/RecipeShareCoach";

import styles from "./RecipeShareCoachSheet.module.css";

/** 기존 상세 메뉴와 같은 실제 시트·선택 항목. 안내 중에는 선택과 실행을 막는다. */
export function RecipeShareCoachSheet({
  isOpen,
  onClose,
  title,
  menuRef,
  onDisplayed,
}: {
  isOpen: boolean;
  onClose: () => void;
  title: string;
  menuRef: RefObject<HTMLSpanElement | null>;
  onDisplayed: () => void;
}) {
  const descriptionId = useId();
  return (
    <BottomSheet
      isOpen={isOpen}
      onClose={onClose}
      title={title}
      truncateTitle
      sheetClassName={styles.coachSheet}
      dimClassName={styles.coachDim}
      describedBy={descriptionId}
      decoration={
        <RecipeShareCoach
          menuRef={menuRef}
          descriptionId={descriptionId}
          onDisplayed={onDisplayed}
        />
      }
      footer={
        <Button data-autofocus="" onClick={onClose}>
          확인
        </Button>
      }
    >
      <fieldset className={styles.actions}>
        <legend className={styles.srOnly}>{title}</legend>
        <OptionItem name={descriptionId} value="DELETE" disabled>
          삭제하기
        </OptionItem>
        <OptionItem name={descriptionId} value="SHARE" disabled>
          <span className={styles.shareHighlight}>공유하기</span>
        </OptionItem>
      </fieldset>
    </BottomSheet>
  );
}
