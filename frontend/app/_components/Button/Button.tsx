import type { AnchorHTMLAttributes, ButtonHTMLAttributes } from "react";

import { cx } from "@/lib/cx";

import styles from "./button.module.css";

type CommonProps = {
  /** 피그마 색: 기본=primary, 위험=danger(계정 삭제·신고·구독 해지) */
  tone?: "primary" | "danger";
  /** 높이: lg=53(화면 아래 버튼), md=44(입력 시트 안 버튼) */
  size?: "lg" | "md";
};

type ButtonElementProps = CommonProps &
  ButtonHTMLAttributes<HTMLButtonElement> & {
    href?: undefined;
    /** 피그마 상태=로딩. 점 세 개를 보여 주고 누를 수 없게 한다. */
    isLoading?: boolean;
  };

type ButtonAnchorProps = CommonProps &
  Omit<AnchorHTMLAttributes<HTMLAnchorElement>, "href"> & {
    /** 있으면 같은 모양의 링크로 그린다. 다른 사이트(GitHub 등) 주소를 그대로 넣는다 */
    href: string;
  };

type ButtonProps = ButtonElementProps | ButtonAnchorProps;

/**
 * 피그마 디자인 시스템 > 2. 버튼 > 버튼. 화면 아래 큰 버튼. 폭은 부모에 맞춰 늘어난다.
 * href가 있으면 같은 모양의 링크(이동), 없으면 버튼(동작)으로 그린다(TextButton과 같은 방식, PR #716 리뷰).
 */
export function Button(props: ButtonProps) {
  if (props.href !== undefined) return <ButtonAnchor {...props} />;
  return <ButtonElement {...props} />;
}

/** 새 창(target="_blank")으로 열면 rel을 주지 않아도 noopener noreferrer를 붙인다 */
function ButtonAnchor({
  tone = "primary",
  size = "lg",
  target,
  rel,
  className,
  children,
  ...rest
}: ButtonAnchorProps) {
  return (
    <a
      target={target}
      rel={rel ?? (target === "_blank" ? "noopener noreferrer" : undefined)}
      className={cx(styles.button, className)}
      data-tone={tone}
      data-size={size}
      {...rest}
    >
      <span className={styles.label}>{children}</span>
    </a>
  );
}

function ButtonElement({
  tone = "primary",
  isLoading = false,
  size = "lg",
  disabled,
  type = "button",
  className,
  children,
  href: _href,
  ...rest
}: ButtonElementProps) {
  return (
    <button
      type={type}
      className={cx(styles.button, className)}
      data-tone={tone}
      data-size={size}
      data-loading={isLoading || undefined}
      disabled={disabled || isLoading}
      aria-busy={isLoading || undefined}
      {...rest}
    >
      <span className={styles.label}>{children}</span>
      {isLoading && (
        <span className={styles.dots} aria-hidden="true">
          <span />
          <span />
          <span />
        </span>
      )}
    </button>
  );
}
