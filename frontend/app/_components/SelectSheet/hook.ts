import { useState } from "react";

export type SelectSheetOptions<T extends string> = {
  isOpen: boolean;
  /** 열 때 미리 골라 둘 값. 단일 선택이면 0~1개 */
  defaultValues: readonly T[];
  /** 확인을 누르면 고른 값을 넘긴다. 시트는 닫지 않으므로 쓰는 화면에서 닫는다. */
  onConfirm: (values: T[]) => void;
  /** 피그마 종류: 단일=라디오, 복수=체크박스 */
  multiple?: boolean;
  /** 서버 요청 중 선택과 중복 제출을 막는다 */
  disabled?: boolean;
};

/** 고른 값. 열 때마다 defaultValues로 되돌린다. 아무것도 안 골랐거나 disabled면 확인해도 넘기지 않는다 */
export function useSelectSheet<T extends string>({
  isOpen,
  defaultValues,
  onConfirm,
  multiple = false,
  disabled = false,
}: SelectSheetOptions<T>) {
  const [selected, setSelected] = useState<T[]>(() => [...defaultValues]);
  // 열 때마다 고른 값을 처음 상태(defaultValues)로 되돌린다. 열림이 바뀐 렌더에서 바로 맞춘다
  const [wasOpen, setWasOpen] = useState(isOpen);
  if (isOpen !== wasOpen) {
    setWasOpen(isOpen);
    if (isOpen) setSelected([...defaultValues]);
  }
  const isEmpty = selected.length === 0;

  const toggle = (value: T) => {
    setSelected((prev) => {
      if (!multiple) return [value];
      return prev.includes(value) ? prev.filter((v) => v !== value) : [...prev, value];
    });
  };

  const confirm = () => {
    if (!disabled && !isEmpty) onConfirm(selected);
  };

  return { selected, isEmpty, toggle, confirm };
}
