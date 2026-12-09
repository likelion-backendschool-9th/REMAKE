"use client";

import { useId } from "react";

import { OtpCell } from "@/components/OtpCell/OtpCell";

import { CODE_LENGTH, type DeletionCodeInputOptions, useDeletionCodeInput } from "./hook";

import styles from "./deletionCodeInput.module.css";

export { CODE_LENGTH };

type DeletionCodeInputProps = DeletionCodeInputOptions & {
  /** 틀린 번호: 칸을 빨갛게 한다. p1.3.3 토스트 프레임은 칸을 파랑으로 두고 토스트만 띄운다 */
  isError?: boolean;
};

/**
 * "인증번호" 라벨 + 6칸. 숫자를 넣으면 다음 칸으로, 빈칸에서 지우면 앞 칸으로 간다.
 * 6자리를 한 번에 붙여 넣거나 자동 완성(one-time-code)으로 받으면 앞에서부터 채운다.
 * 칸은 정사각형이고, 6칸이 줄 폭을 나눠 가져 화면이 넓어지면 함께 커진다(360 폭에서 46×46).
 */
export function DeletionCodeInput({ isError = false, ...options }: DeletionCodeInputProps) {
  const labelId = useId();
  const input = useDeletionCodeInput(options);

  return (
    <div className={styles.field}>
      <p id={labelId} className={styles.label}>
        인증번호
      </p>
      <div className={styles.cells} role="group" aria-labelledby={labelId}>
        {options.digits.map((digit, index) => (
          <OtpCell
            // 칸 6개는 순서가 바뀌지 않아 위치(index)를 key로 쓴다
            key={index}
            ref={(element) => input.registerCell(index, element)}
            value={digit}
            isError={isError}
            className={styles.cell}
            aria-label={`인증번호 ${index + 1}번째 자리`}
            // 자동 완성은 첫 칸에서 6자리를 한 번에 넣는다. 나머지 칸은 2자:
            // 이미 숫자가 있는 칸에 커서가 있어도(터치 기기는 선택이 풀리기 쉬움) 새 숫자를 받을 수 있게 한다
            maxLength={index === 0 ? CODE_LENGTH : 2}
            onChange={(event) => input.handleChange(index, event.target.value)}
            onBeforeInput={(event) =>
              input.handleBeforeInput(index, (event.nativeEvent as InputEvent).data, () =>
                event.preventDefault(),
              )
            }
            onKeyDown={(event) => input.handleKeyDown(index, event)}
            onPaste={(event) => input.handlePaste(index, event)}
            onFocus={(event) => event.target.select()}
          />
        ))}
      </div>
    </div>
  );
}
