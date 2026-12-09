"use client";

import { useState } from "react";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { Drawer } from "@/components/Drawer/Drawer";
import type { AllergenCode } from "@/lib/allergens";

import {
  AllergenSelector,
  toggleAllergen,
} from "../../../../_components/AllergenSelector/AllergenSelector";

import styles from "./allergenDrawer.module.css";

const TITLE = "레시피에서 제외할 재료를 선택해 주세요!";

type AllergenDrawerProps = {
  isOpen: boolean;
  onClose: () => void;
  /** 열 때 추가로 골라 둔 알레르기 재료 */
  defaultCodes: readonly AllergenCode[];
  /** 설정에 등록한 내 알레르기. 기본 선택되며 해제할 수 없다 */
  lockedCodes?: readonly AllergenCode[];
  /** 확인 시 추가로 고른 알레르기 코드만 돌려준다(내 설정 알레르기는 서버가 항상 합집합으로 제외) */
  onConfirm: (extraCodes: AllergenCode[]) => void;
};

/**
 * 피그마 p4.1.2-커스텀 레시피 생성-알레르기 재료: 이번 레시피에서 뺄 알레르기 재료 칩(설정 p1.3.2와 같은 19개).
 * 설정에 등록한 내 알레르기는 기본 선택(잠금)으로 보여 주고, 함께 먹는 사람의 알레르기만 추가로 고른다.
 * 설정의 제외 재료는 바꾸지 않고 이번 생성 요청에만 쓴다.
 */
export function AllergenDrawer({
  isOpen,
  onClose,
  defaultCodes,
  lockedCodes = [],
  onConfirm,
}: AllergenDrawerProps) {
  return (
    <Drawer
      isOpen={isOpen}
      onClose={onClose}
      title={TITLE}
      hideTitle
      contentClassName={styles.content}
    >
      {isOpen && (
        <AllergenBody defaultCodes={defaultCodes} lockedCodes={lockedCodes} onConfirm={onConfirm} />
      )}
    </Drawer>
  );
}

function AllergenBody({
  defaultCodes,
  lockedCodes = [],
  onConfirm,
}: Pick<AllergenDrawerProps, "defaultCodes" | "lockedCodes" | "onConfirm">) {
  const lockedSet = new Set(lockedCodes);
  const [selected, setSelected] = useState<ReadonlySet<AllergenCode>>(
    () => new Set([...lockedCodes, ...defaultCodes]),
  );

  return (
    <>
      <h2 className={styles.title}>{TITLE}</h2>
      {lockedCodes.length > 0 && (
        <p className={styles.hint}>
          설정에 등록한 알레르기는 기본으로 제외돼요. 함께 먹는 사람의 알레르기를 추가로 선택할 수
          있어요.
        </p>
      )}
      <AllergenSelector
        selected={selected}
        lockedCodes={lockedSet}
        onToggle={(code) => {
          if (lockedSet.has(code)) return;
          setSelected((prev) => toggleAllergen(prev, code));
        }}
      />
      <BottomBar>
        <Button onClick={() => onConfirm([...selected].filter((code) => !lockedSet.has(code)))}>
          {selected.size}개의 재료 제외
        </Button>
      </BottomBar>
    </>
  );
}
