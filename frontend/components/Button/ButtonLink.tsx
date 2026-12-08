import type { AnchorHTMLAttributes } from "react";

import { cx } from "@/lib/cx";

import styles from "./Button.module.css";

type ButtonLinkProps = Omit<AnchorHTMLAttributes<HTMLAnchorElement>, "href"> & {
  /** 이동할 주소. 다른 사이트(GitHub 등) 주소를 그대로 넣는다 */
  href: string;
  /** 피그마 색: 기본=primary, 위험=danger */
  tone?: "primary" | "danger";
  /** 높이: lg=53(화면 아래 버튼), md=44(입력 시트 안 버튼) */
  size?: "lg" | "md";
};

/**
 * Button과 같은 모양의 링크(피그마 2. 버튼 > 버튼). 누르면 다른 주소로 이동하는 화면 아래 버튼에 쓴다.
 * 새 창(target="_blank")으로 열면 rel을 주지 않아도 noopener noreferrer를 붙인다
 */
export function ButtonLink({
  href,
  tone = "primary",
  size = "lg",
  target,
  rel,
  className,
  children,
  ...rest
}: ButtonLinkProps) {
  return (
    <a
      href={href}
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
