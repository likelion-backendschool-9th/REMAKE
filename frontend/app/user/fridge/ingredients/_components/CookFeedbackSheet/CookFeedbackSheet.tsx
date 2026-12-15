"use client";

import { type KeyboardEvent, useRef, useState } from "react";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";

import styles from "./cookFeedbackSheet.module.css";

const CHOICES = [
  { value: true, label: "추천해요" },
  { value: false, label: "추천하지 않아요" },
] as const;

type CookFeedbackSheetProps = {
  /** 요리를 마친 레시피 id. 없으면 닫힘 */
  recipeId: number | null;
  /** 닫기·딤·Esc·뒤로 가기. 답을 보내지 않고 닫는다 */
  onClose: () => void;
  /** 보내기: 고른 추천 여부. 이벤트(E50) 전송과 시트 닫기는 쓰는 쪽에서 한다 */
  onSubmit: (recipeId: number, recommended: boolean) => void;
  /** 처음부터 골라 둘 값. 미리보기용(p2-냉장고-레시피 추천 여부-선택) */
  initialRecommended?: boolean;
};

/**
 * 피그마 p2-냉장고-레시피 추천 여부. 요리 차감(API 32) 뒤 냉장고로 오면 뜬다(#325, domain-rules).
 * 추천해요/추천하지 않아요 중 하나를 골라야 보내기가 켜진다. 답은 이벤트 E50으로만 남는다(새 API·테이블 없음).
 */
export function CookFeedbackSheet({
  recipeId,
  onClose,
  onSubmit,
  initialRecommended,
}: CookFeedbackSheetProps) {
  return (
    <BottomSheet isOpen={recipeId !== null} onClose={onClose} title="이 레시피 어땠나요?">
      {/* 열 때마다 고른 값을 비우려고 레시피가 있을 때만 그린다 */}
      {recipeId !== null && (
        <CookFeedbackForm
          key={recipeId}
          initialRecommended={initialRecommended}
          onSubmit={(recommended) => onSubmit(recipeId, recommended)}
        />
      )}
    </BottomSheet>
  );
}

function CookFeedbackForm({
  initialRecommended,
  onSubmit,
}: {
  initialRecommended?: boolean;
  onSubmit: (recommended: boolean) => void;
}) {
  const [recommended, setRecommended] = useState<boolean | null>(initialRecommended ?? null);
  const refs = useRef<Array<HTMLButtonElement | null>>([]);

  // 라디오 묶음 키보드 동작: 화살표로 옮기면서 고른다
  const handleKeyDown = (event: KeyboardEvent, index: number) => {
    const delta = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[event.key];
    if (!delta) return;
    event.preventDefault();
    const next = (index + delta + CHOICES.length) % CHOICES.length;
    setRecommended(CHOICES[next].value);
    refs.current[next]?.focus();
  };

  // 아무것도 안 골랐으면 첫 버튼으로 탭 이동이 들어온다
  const focusIndex = Math.max(
    0,
    CHOICES.findIndex((choice) => choice.value === recommended),
  );

  return (
    <div className={styles.body}>
      <p className={styles.description}>서비스 개선을 위해 레시피 추천 여부를 알려 주세요</p>
      <div className={styles.choices} role="radiogroup" aria-label="레시피 추천 여부">
        {CHOICES.map((choice, index) => (
          <button
            key={choice.label}
            ref={(el) => {
              refs.current[index] = el;
            }}
            type="button"
            role="radio"
            aria-checked={choice.value === recommended}
            tabIndex={index === focusIndex ? 0 : -1}
            className={styles.choice}
            onClick={() => setRecommended(choice.value)}
            onKeyDown={(event) => handleKeyDown(event, index)}
          >
            {choice.label}
          </button>
        ))}
      </div>
      <Button
        disabled={recommended === null}
        onClick={() => {
          if (recommended !== null) onSubmit(recommended);
        }}
      >
        보내기
      </Button>
    </div>
  );
}
