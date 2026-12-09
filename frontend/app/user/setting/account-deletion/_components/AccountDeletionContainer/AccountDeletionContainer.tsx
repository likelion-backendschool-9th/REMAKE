"use client";

import { Button } from "@/components/Button/Button";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";
import { getErrorMessageByCode } from "@/lib/error-messages";

import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { DeletionCodeInput } from "../DeletionCodeInput/DeletionCodeInput";
import { type AccountDeletionContainerOptions, useAccountDeletionContainer } from "./hook";

import styles from "./accountDeletionContainer.module.css";

type AccountDeletionContainerProps = AccountDeletionContainerOptions & {
  /** 처음부터 포커스를 둘 칸. 미리보기용(p1.3.3-계정 삭제-포커스) */
  initialFocusIndex?: number;
};

/**
 * p1.3.3 계정 삭제 이메일 인증번호(카카오·구글 회원). 6자리를 다 넣어야 "계정 삭제"가 활성이 된다.
 * 틀림·만료·횟수 초과는 칸을 파랑(입력됨)으로 두고 오류 토스트로 알린다
 * (에러 정의서 11/22: 칸 아래 빨간 글자 대신 토스트. 피그마 토스트 프레임).
 * 상태: 빈칸 / 포커스 / 6자리(액티브) / 토스트(틀림·만료·횟수 초과).
 * 번호는 설정의 계정 삭제 모달이 API 9로 보낸 뒤 이 화면으로 온다. 남은 시간은 그 응답의 expiresAt으로 센다(#98).
 * 주소로 바로 들어오면 보낸 번호가 없어 00:00이고 "재전송하기"로 받는다. 5번 틀리면 10분 동안 재전송·삭제가 막힌다(#442).
 * 삭제(API 10)에 성공하면 서버가 로그인 쿠키를 지운다. 쿼리 캐시를 비우고 "계정을 삭제했습니다" 토스트와 함께 로그인 화면으로 간다.
 */
export function AccountDeletionContainer({
  initialFocusIndex,
  ...options
}: AccountDeletionContainerProps) {
  const deletion = useAccountDeletionContainer(options);
  const { toast } = deletion;

  return (
    <>
      <QuestionLayout
        title="계정 삭제를 위해 인증번호를 전송했어요"
        description="인증번호 6자리를 이메일로 전송했어요"
        footer={
          <Button
            tone="danger"
            disabled={!deletion.isComplete}
            // 성공하면 로그인 화면으로 옮겨 갈 때까지 다시 누르지 못하게 한다
            isLoading={deletion.isDeleting}
            onClick={deletion.remove}
          >
            계정 삭제
          </Button>
        }
      >
        <div className={styles.body}>
          <DeletionCodeInput
            digits={deletion.digits}
            onChange={deletion.changeDigits}
            focusIndex={initialFocusIndex}
          />
          <div className={styles.resend}>
            <p className={styles.timer}>
              <span className={styles.srOnly}>남은 시간 </span>
              <time>{deletion.countdown}</time>
            </p>
            <TextButton
              tone="danger"
              className={styles.resendButton}
              disabled={deletion.isResending || deletion.isDeleting}
              onClick={deletion.resend}
            >
              재전송하기
            </TextButton>
          </div>
        </div>
      </QuestionLayout>

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {getErrorMessageByCode(toast.value)}
          </Toast>
        )}
      </div>
    </>
  );
}
