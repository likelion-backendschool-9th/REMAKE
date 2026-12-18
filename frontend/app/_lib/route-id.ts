/**
 * 주소의 id 값(경로의 [id], ?recipeId= 등)을 양의 정수로 읽는다. 상세 화면은 이 값을 브라우저에서 읽어 정적 셸로 둔다.
 * 형식이 틀리거나 안전한 정수 범위를 넘으면 null이다. 화면은 null이면 요청 없이 "찾을 수 없어요"를 보인다
 */
export function parseRouteId(raw: string | null | undefined): number | null {
  if (!raw || !/^[1-9]\d*$/.test(raw)) return null;
  const value = Number(raw);
  return Number.isSafeInteger(value) ? value : null;
}
