import { type ClipboardEvent, type KeyboardEvent, useEffect, useRef } from "react";

export const CODE_LENGTH = 6;

export type DeletionCodeInputOptions = {
  /** 칸마다 숫자 한 개(빈칸은 "") */
  digits: string[];
  onChange: (digits: string[]) => void;
  /** 처음 포커스를 둘 칸. 미리보기(p1.3.3-포커스)용. 없으면 사용자가 칸을 누를 때까지 포커스가 없다 */
  focusIndex?: number;
};

/**
 * 6칸 입력의 포커스 이동과 채우기. 숫자를 넣으면 다음 칸으로, 빈칸에서 지우면 앞 칸으로 간다.
 * 6자리를 한 번에 붙여 넣거나 자동 완성(one-time-code)으로 받으면 앞에서부터 채운다.
 */
export function useDeletionCodeInput({ digits, onChange, focusIndex }: DeletionCodeInputOptions) {
  const cellsRef = useRef<Array<HTMLInputElement | null>>([]);

  useEffect(() => {
    if (focusIndex === undefined) return;
    cellsRef.current[focusIndex]?.focus();
  }, [focusIndex]);

  const focusCell = (index: number) => {
    cellsRef.current[Math.max(0, Math.min(index, CODE_LENGTH - 1))]?.focus();
  };

  /** index 칸부터 숫자들을 채운다 */
  const fillFrom = (index: number, raw: string) => {
    const numbers = raw
      .replace(/\D/g, "")
      .slice(0, CODE_LENGTH - index)
      .split("");
    if (numbers.length === 0) return;
    const next = [...digits];
    numbers.forEach((digit, offset) => {
      next[index + offset] = digit;
    });
    onChange(next);
    focusCell(index + numbers.length);
  };

  return {
    /** 칸 요소를 기억한다(ref 콜백) */
    registerCell: (index: number, element: HTMLInputElement | null) => {
      cellsRef.current[index] = element;
    },
    handleChange: (index: number, value: string) => {
      const digit = digits[index];
      if (value === "") {
        const next = [...digits];
        next[index] = "";
        onChange(next);
        return;
      }
      // 이미 숫자가 있는 칸에 한 글자를 더 쳤으면(앞·뒤 어디든) 원래 숫자 하나를 빼고 새 글자만 쓴다
      const typed = digit && value.length === digit.length + 1 ? value.replace(digit, "") : value;
      fillFrom(index, typed);
    },
    /** 칸의 숫자와 같은 숫자를 다시 치면 값이 그대로라 onChange가 불리지 않는다. 다음 칸으로만 넘긴다 */
    handleBeforeInput: (index: number, typed: string | null, preventDefault: () => void) => {
      if (typed && typed === digits[index]) {
        preventDefault();
        focusCell(index + 1);
      }
    },
    handleKeyDown: (index: number, event: KeyboardEvent<HTMLInputElement>) => {
      if (event.key === "Backspace" && digits[index] === "" && index > 0) {
        event.preventDefault();
        const next = [...digits];
        next[index - 1] = "";
        onChange(next);
        focusCell(index - 1);
      }
    },
    handlePaste: (index: number, event: ClipboardEvent<HTMLInputElement>) => {
      event.preventDefault();
      fillFrom(index, event.clipboardData.getData("text"));
    },
  };
}
