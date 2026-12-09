"use client";

import { useCallback, useLayoutEffect, useRef } from "react";

/**
 * 떠난 화면은 지워지지 않고 숨겨진 채 상태가 남는다(cacheComponents의 Activity). 그래서 저장에 성공해 다른 화면으로 옮긴 뒤
 * 다시 들어오면 mutation의 성공 상태·입력값이 그대로 보인다(#710: 저장 버튼 로딩 고착).
 * 돌려받은 함수(arm)를 부른 뒤 화면이 숨겨지면 reset을 한 번 부른다. arm하지 않고 그냥 나갔다 오면 상태를 그대로 둔다.
 * 숨겨질 때 도는 useLayoutEffect 정리 함수에서 부른다(#589 AddIngredientContainer와 같은 방식).
 */
export function useResetOnHide(reset: () => void): () => void {
  const armed = useRef(false);
  const latestReset = useRef(reset);
  useLayoutEffect(() => {
    latestReset.current = reset;
  });
  useLayoutEffect(
    () => () => {
      if (!armed.current) return;
      armed.current = false;
      latestReset.current();
    },
    [],
  );
  return useCallback(() => {
    armed.current = true;
  }, []);
}
