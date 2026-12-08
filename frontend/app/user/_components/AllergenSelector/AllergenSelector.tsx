"use client";

import { ForbiddenCircleIcon } from "@solar-icons/react/linear";

import { Chip } from "@/components/Chip/Chip";
import { type AllergenCode, ALLERGENS } from "@/lib/allergens";

import styles from "./AllergenSelector.module.css";

type AllergenSelectorProps = {
  selected: ReadonlySet<AllergenCode>;
  onToggle: (code: AllergenCode) => void;
  /** 기본 선택되어 해제할 수 없는 알레르기 코드(예: 커스텀 레시피의 내 설정 알레르기) */
  lockedCodes?: ReadonlySet<AllergenCode>;
};

/**
 * "N개의 재료 제외" + 알레르기 칩 19개. 여러 개 고른다.
 * 온보딩 p1.2, 설정 p1.3.2, 커스텀 레시피 p4.1.2가 쓴다.
 */
export function AllergenSelector({ selected, onToggle, lockedCodes }: AllergenSelectorProps) {
  const selectedCount = ALLERGENS.filter(
    ({ code }) => selected.has(code) || (lockedCodes?.has(code) ?? false),
  ).length;

  return (
    <>
      <p className={styles.count} aria-live="polite">
        <ForbiddenCircleIcon className={styles.countIcon} aria-hidden="true" />
        <span>
          <span className={styles.countNumber} data-active={selectedCount > 0 || undefined}>
            {selectedCount}개
          </span>
          의 재료 제외
        </span>
      </p>

      <div className={styles.chips} role="group" aria-label="제외할 재료">
        {ALLERGENS.map(({ code, name }) => {
          const isLocked = lockedCodes?.has(code) ?? false;
          const isSelected = selected.has(code) || isLocked;
          return (
            <Chip
              key={code}
              variant="soft"
              isSelected={isSelected}
              aria-disabled={isLocked || undefined}
              className={isLocked ? styles.lockedChip : undefined}
              onClick={() => {
                if (!isLocked) onToggle(code);
              }}
            >
              {name}
            </Chip>
          );
        })}
      </div>
    </>
  );
}

/** 고른 코드 집합에서 하나를 넣거나 뺀 새 집합 */
export function toggleAllergen(
  prev: ReadonlySet<AllergenCode>,
  code: AllergenCode,
): ReadonlySet<AllergenCode> {
  const next = new Set(prev);
  if (next.has(code)) next.delete(code);
  else next.add(code);
  return next;
}
