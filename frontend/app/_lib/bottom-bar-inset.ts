// 화면 아래 고정 영역(app/_components/BottomBar)의 높이를 html의 CSS 변수 --bottom-bar-height로 알린다.
// 화면 위에 떠 있는 버튼이 고정 영역을 가리지 않고 그 위에 뜨도록 쓴다(예: bottom: calc(var(--bottom-bar-height, 0px) + 12px)).
// 시트·드로워 안 고정 영역까지 함께 열려 있을 수 있어 가장 높은 값을 쓴다. 모두 사라지면 변수를 지운다.

const heights = new Map<symbol, number>();

function apply() {
  const root = document.documentElement;
  const height = Math.max(0, ...heights.values());
  if (height > 0) root.style.setProperty("--bottom-bar-height", `${height}px`);
  else root.style.removeProperty("--bottom-bar-height");
}

/** 고정 영역 하나의 높이를 알린다. null이면 그 영역이 사라졌다 */
export function reportBottomBarHeight(key: symbol, height: number | null) {
  if (height === null) heights.delete(key);
  else heights.set(key, height);
  apply();
}
