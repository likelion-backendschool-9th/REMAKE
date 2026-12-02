import { SmallButton } from "@/components/SmallButton/SmallButton";
import { cx } from "@/lib/cx";

import styles from "./ListErrorState.module.css";

type ListErrorStateProps = {
  /** 화면 문구(getErrorMessage). 인터넷이 끊겼으면 "인터넷 연결을 확인해 주세요"(NETWORK_OFFLINE) */
  message: string;
  /** "다시 시도". 없으면 버튼을 그리지 않는다 */
  onRetry?: () => void;
  /** 다시 받는 중이면 버튼을 잠근다 */
  isRetrying?: boolean;
  /** 이 목록의 빈 상태(EmptyState)에 준 className. 빈 목록과 같은 자리·크기에 그린다 */
  className?: string;
};

/**
 * 피그마 네트워크 에러-요청 실패(6263-5162). 목록을 받지 못했을 때 빈 목록 자리 가운데에 문구 + "다시 시도".
 * 화면 전체가 아니라 목록 자리만 바꾼다(위쪽 제목·필터·월 선택은 그대로 둬서 다른 조건을 고를 수 있다).
 */
export function ListErrorState({
  message,
  onRetry,
  isRetrying = false,
  className,
}: ListErrorStateProps) {
  return (
    <div className={cx(styles.root, className)} role="alert">
      <p className={styles.message}>{message}</p>
      {onRetry && (
        <SmallButton onClick={onRetry} disabled={isRetrying}>
          다시 시도
        </SmallButton>
      )}
    </div>
  );
}
