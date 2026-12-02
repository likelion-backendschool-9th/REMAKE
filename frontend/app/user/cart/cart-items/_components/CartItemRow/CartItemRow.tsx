import { useId } from "react";
import Image from "next/image";

import { AltArrowDownIcon } from "@solar-icons/react/linear";

import { Checkbox } from "@/components/Checkbox/Checkbox";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { formatUnitAmount, getCategoryImage } from "@/lib/ingredients";

import type { CartGroup } from "../../_lib/cart";

import styles from "./CartItemRow.module.css";

type CartItemRowProps = {
  group: CartGroup;
  isChecked: boolean;
  disabled?: boolean;
  /** 삭제 모드면 체크가 빨강 */
  isDeleteMode: boolean;
  /** 레시피별 줄을 펼쳤는지(레시피가 둘 이상일 때만) */
  isExpanded: boolean;
  onToggle: () => void;
  onToggleExpand: () => void;
  /** 바꿀 장바구니 항목 id */
  onChangeAmount: (id: number) => void;
};

/**
 * 피그마 p7 장바구니 리스트 한 줄: 체크박스 + 그림 44×29 + 레시피 이름(Remake/assist) + 재료·수량(Remake/content) + "수량 변경".
 * 체크박스·그림·글을 눌러도 선택이 바뀐다(라벨).
 * 같은 재료(이름·단위)가 여러 레시피에 있으면 한 줄로 묶어 합계를 보이고, 레시피 자리에 "레시피 N개"를 쓴다.
 * 오른쪽 버튼으로 레시피별 줄을 펼치고, 수량은 펼친 줄에서 레시피마다 바꾼다(API 46은 한 줄씩 바꾼다).
 */
export function CartItemRow({
  group,
  isChecked,
  disabled = false,
  isDeleteMode,
  isExpanded,
  onToggle,
  onToggleExpand,
  onChangeAmount,
}: CartItemRowProps) {
  const inputId = useId();
  const listId = useId();
  const [first] = group.items;
  const isGroup = group.items.length > 1;
  const amountText = formatUnitAmount(group.amount, group.unit);

  return (
    <div className={styles.item}>
      <div className={styles.row}>
        <label htmlFor={inputId} className={styles.select}>
          <Checkbox
            id={inputId}
            checked={isChecked}
            disabled={disabled}
            onChange={onToggle}
            tone={isDeleteMode ? "danger" : "primary"}
          />
          <span className={styles.body}>
            <Image
              src={getCategoryImage(group.categoryCode)}
              alt=""
              width={44}
              height={29}
              className={styles.image}
            />
            <span className={styles.text}>
              <span className={styles.recipe}>
                {isGroup ? `레시피 ${group.items.length}개` : first.recipeTitle}
              </span>
              <span className={styles.name}>
                {group.name} {amountText}
              </span>
            </span>
          </span>
        </label>
        {isGroup ? (
          <button
            type="button"
            className={styles.expand}
            onClick={onToggleExpand}
            aria-expanded={isExpanded}
            aria-controls={listId}
            aria-label={`${group.name} 레시피별 수량 ${isExpanded ? "접기" : "펼치기"}`}
          >
            <AltArrowDownIcon className={styles.arrow} aria-hidden="true" />
          </button>
        ) : (
          // "약간"은 숫자가 없어 바꿀 수량이 없다
          <SmallButton
            onClick={() => onChangeAmount(first.id)}
            disabled={disabled || first.unit === "TO_TASTE"}
            aria-label={`${first.name} 수량 변경`}
          >
            수량 변경
          </SmallButton>
        )}
      </div>
      {isGroup && isExpanded && (
        <ul id={listId} className={styles.recipes}>
          {group.items.map((item) => (
            <li key={item.id} className={styles.recipeRow}>
              <span className={styles.recipeText}>
                <span className={styles.recipeTitle}>{item.recipeTitle}</span>
                <span className={styles.recipeAmount}>
                  {formatUnitAmount(item.amount, item.unit)}
                </span>
              </span>
              <SmallButton
                onClick={() => onChangeAmount(item.id)}
                disabled={disabled || item.unit === "TO_TASTE"}
                aria-label={`${item.recipeTitle}의 ${item.name} 수량 변경`}
              >
                수량 변경
              </SmallButton>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
