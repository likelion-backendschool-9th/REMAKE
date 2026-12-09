import { CloseIcon } from "@solar-icons/react/linear";

import { IconButton } from "@/components/IconButton/IconButton";
import { cx } from "@/lib/cx";

import styles from "./sheetHeader.module.css";

type SheetHeaderProps = {
  title: string;
  /** 시트의 aria-labelledby가 가리킬 제목 id */
  titleId: string;
  onClose: () => void;
  className?: string;
  /** 긴 데이터 제목만 한 줄로 표시하며 접근성 이름은 전체 문자열을 유지한다. */
  truncateTitle?: boolean;
};

/** 피그마 디자인 시스템 > 6. 겹쳐 뜨는 것 > 시트 제목. 바텀시트·입력 시트 맨 위 제목 + 닫기. */
export function SheetHeader({
  title,
  titleId,
  onClose,
  className,
  truncateTitle = false,
}: SheetHeaderProps) {
  return (
    <div className={cx(styles.header, className)}>
      <h2 id={titleId} className={styles.title} data-truncate={truncateTitle || undefined}>
        {title}
      </h2>
      <IconButton
        icon={<CloseIcon strokeWidth={2.25} />}
        iconSize={16}
        label="닫기"
        onClick={onClose}
      />
    </div>
  );
}
