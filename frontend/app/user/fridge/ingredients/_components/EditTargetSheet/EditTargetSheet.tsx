"use client";

import { useQueries } from "@tanstack/react-query";

import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { formatWon } from "@/lib/format";
import { formatAmount } from "@/lib/ingredients";
import { fetchIngredientDetail, ingredientKeys } from "@/lib/queries/ingredients";

type EditTargetSheetProps = {
  /** 묶인 원본 id(등록 순). 2개 이상일 때만 연다 */
  ingredientIds: readonly number[] | null;
  name: string;
  onClose: () => void;
  onSelect: (id: number) => void;
};

/**
 * 냉장고 목록에서 같은 재료·같은 소비기한으로 묶인 줄(#614)의 수정 대상 고르기. 피그마에 없는 화면이라 선택 바텀시트를 그대로 쓴다.
 * 원본마다 가격·영수증 연결·사용 기록이 달라서 묶음 전체를 한 번에 고치지 않고, 고른 원본 하나를 지금의 수정 화면에서 고친다.
 * 항목 글은 등록 순서와 그 원본의 남은 양·가격(상세 API 13)이다. 상세를 받기 전에는 등록 순서만 보인다.
 */
export function EditTargetSheet({ ingredientIds, name, onClose, onSelect }: EditTargetSheetProps) {
  const ids = ingredientIds ?? [];
  const details = useQueries({
    queries: ids.map((id) => ({
      queryKey: ingredientKeys.detail(id),
      queryFn: () => fetchIngredientDetail(id),
      // 수정 화면과 같은 키라, 닫으면 바로 버려 수정 화면이 예전 값을 먼저 보이지 않게 한다(useIngredientDetailQuery와 같음)
      gcTime: 0,
    })),
  });

  const options = ids.map((id, index) => {
    const detail = details[index]?.data;
    const parts = [`${index + 1}번째로 넣은 것`];
    if (detail) {
      parts.push(formatAmount(detail.amount, detail.unit));
      if (detail.price != null) parts.push(formatWon(detail.price));
    }
    return { value: String(id), label: parts.join(" · ") };
  });

  return (
    <SelectSheet
      isOpen={ids.length > 1}
      onClose={onClose}
      title={`수정할 ${name} 고르기`}
      truncateTitle
      options={options}
      defaultValues={[]}
      confirmLabel="수정하기"
      notice="같은 소비기한의 재료를 한 줄로 모아 보여 줘요. 넣은 것마다 따로 고칠 수 있어요."
      onConfirm={([value]) => {
        if (value) onSelect(Number(value));
      }}
    />
  );
}
