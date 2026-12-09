"use client";

import { useId, useState } from "react";
import Link from "next/link";

import { AltArrowDownIcon, AltArrowRightIcon, AltArrowUpIcon } from "@solar-icons/react/linear";

import { Drawer } from "@/components/Drawer/Drawer";
import { cx } from "@/lib/cx";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";

import { SITEMAP, type SitemapLink } from "../../_lib/sitemap";

import styles from "./SitemapDrawer.module.css";

type SitemapDrawerProps = {
  isOpen: boolean;
  onClose: () => void;
};

/**
 * 피그마 p1.3-사이트맵 드로워(6408:6278). 설정의 "사이트맵"에서 여는 화면 전체 드로워라 주소가 따로 없다.
 * 묶음 머리를 누르면 여닫고(열림=위 화살표, 처음엔 모두 열림), 화면 행을 누르면 드로워를 닫고 그 화면으로 간다.
 */
export function SitemapDrawer({ isOpen, onClose }: SitemapDrawerProps) {
  const idPrefix = useId();
  // 접어 둔 묶음 제목. 드로워를 다시 열어도 이 화면에 있는 동안은 그대로 둔다
  const [collapsed, setCollapsed] = useState<ReadonlySet<string>>(() => new Set());

  const toggleGroup = (title: string) => {
    setCollapsed((prev) => {
      const next = new Set(prev);
      if (next.has(title)) next.delete(title);
      else next.add(title);
      return next;
    });
  };

  return (
    <Drawer isOpen={isOpen} onClose={onClose} title="사이트맵" contentClassName={styles.content}>
      <ul className={styles.list}>
        {SITEMAP.map((entry, index) => {
          if (entry.kind === "link") {
            return (
              <li key={entry.link.href} className={styles.card}>
                <PageLink link={entry.link} variant="single" onNavigate={onClose} />
              </li>
            );
          }
          const isExpanded = !collapsed.has(entry.title);
          const linksId = `${idPrefix}-${index}`;
          const ArrowIcon = isExpanded ? AltArrowUpIcon : AltArrowDownIcon;
          return (
            <li key={entry.title} className={styles.card}>
              <h3 className={styles.groupHeading}>
                <button
                  type="button"
                  className={styles.groupHeader}
                  aria-expanded={isExpanded}
                  aria-controls={linksId}
                  onClick={() => toggleGroup(entry.title)}
                >
                  {entry.title}
                  <ArrowIcon className={styles.icon} aria-hidden="true" />
                </button>
              </h3>
              <ul id={linksId} className={styles.links} hidden={!isExpanded}>
                {entry.links.map((link) => (
                  <li key={link.href}>
                    <PageLink link={link} variant="nested" onNavigate={onClose} />
                  </li>
                ))}
              </ul>
            </li>
          );
        })}
      </ul>
    </Drawer>
  );
}

type PageLinkProps = {
  link: SitemapLink;
  /** nested=묶음 안 행(들여쓰기 28, text/body), single=화면 하나뿐인 카드(장바구니·알림, text/title) */
  variant: "nested" | "single";
  onNavigate: () => void;
};

/** 피그마 사이트맵/페이지: 화면 이름 + 오른쪽 화살표. 다른 화면으로 가기 전에 드로워를 먼저 닫는다(blueprint §7.1) */
function PageLink({ link, variant, onNavigate }: PageLinkProps) {
  return (
    <Link
      href={link.href}
      className={cx(styles.page, variant === "single" ? styles.single : styles.nested)}
      onClick={onNavigate}
      transitionTypes={[...TRANSITION_FORWARD]}
    >
      {link.label}
      <AltArrowRightIcon className={styles.icon} aria-hidden="true" />
    </Link>
  );
}
