"use client";

import Image from "next/image";
import Link from "next/link";

import type { ExpiryStatus } from "@/components/ExpiryLabel/ExpiryLabel";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";

import { ExpirySummary } from "../ExpirySummary/ExpirySummary";

import styles from "./fridgeHero.module.css";

type FridgeHeroProps = {
  total: number;
  counts: Record<ExpiryStatus, number>;
  selectedStatus: ExpiryStatus | null;
  onSelectStatus: (status: ExpiryStatus | null) => void;
  isLoading?: boolean;
};

/** 피그마 p2-냉장고(6485:10324) 꾸밈 그림. 크기는 피그마 그림 한 변(px). 위치·회전·투명도는 CSS(data-decoration) */
const DECORATIONS = [
  { name: "banana", src: "/images/fridge/banana.webp", size: 220 },
  { name: "apple", src: "/images/fridge/apple.webp", size: 197 },
  { name: "broccoli", src: "/images/fridge/broccoli.webp", size: 57 },
  { name: "ice-large", src: "/images/fridge/ice.webp", size: 98 },
  { name: "ice-small", src: "/images/fridge/ice.webp", size: 58 },
  { name: "garlic", src: "/images/fridge/garlic.webp", size: 30 },
] as const;

/** p2 냉장고 위쪽: "냉장고에 재료가 N개 있어요", 레시피 생성 링크, 꾸밈 그림, 요약 숫자 카드. */
export function FridgeHero({
  total,
  counts,
  selectedStatus,
  onSelectStatus,
  isLoading = false,
}: FridgeHeroProps) {
  return (
    <section className={styles.hero} aria-labelledby="fridge-hero-title">
      {/* 피그마 꾸밈 그림(바나나·사과·브로콜리·얼음 2·마늘). 그리는 순서대로 겹친다 */}
      <div className={styles.decorations} aria-hidden="true">
        {DECORATIONS.map((item, index) => (
          <Image
            key={item.name}
            src={item.src}
            alt=""
            width={item.size}
            height={item.size}
            className={styles.decoration}
            data-decoration={item.name}
            priority={index < 2}
          />
        ))}
      </div>

      <div className={styles.copy}>
        <div className={styles.titleSlot}>
          {isLoading ? (
            <>
              <h1 id="fridge-hero-title" className={styles.srOnly}>
                냉장고
              </h1>
              <Skeleton width="7.5625rem" height="2.375rem" />
            </>
          ) : (
            <h1
              id="fridge-hero-title"
              className={styles.title}
              data-empty={total === 0 || undefined}
            >
              {total === 0 ? (
                <>
                  냉장고가
                  <br />
                  비어 있어요
                </>
              ) : (
                <>
                  냉장고에 재료가
                  <br />
                  {total}개 있어요
                </>
              )}
            </h1>
          )}
        </div>
        <Link
          href="/user/recipe/saved-recipes"
          className={styles.recipeLink}
          transitionTypes={[...TRANSITION_FORWARD]}
        >
          AI를 사용해 레시피 생성하기
        </Link>
      </div>

      <div className={styles.summary}>
        <ExpirySummary
          counts={counts}
          selected={selectedStatus}
          onSelect={onSelectStatus}
          isLoading={isLoading}
        />
      </div>
    </section>
  );
}
