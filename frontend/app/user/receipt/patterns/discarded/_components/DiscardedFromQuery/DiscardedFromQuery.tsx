"use client";

import { useSearchParams } from "next/navigation";

import { DiscardedContainer } from "../DiscardedContainer/DiscardedContainer";

/**
 * 주소의 ?month=("2026-11")를 브라우저에서 읽어 그 달을 연다.
 * 서버에서 searchParams를 읽으면 화면 전체가 요청마다 동적 렌더(no-store)가 되어 HTML 캐시와 bfcache를 못 쓴다
 */
export function DiscardedFromQuery() {
  const months = useSearchParams().getAll("month");
  // 같은 키가 여러 번 오면 형식이 틀린 값처럼 이번 달로 본다(범위는 오늘 날짜가 필요해 화면에서 확인)
  return <DiscardedContainer live month={months.length === 1 ? months[0] : undefined} />;
}
