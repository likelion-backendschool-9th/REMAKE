"use client";

import type { ComponentProps } from "react";

import { MainHeader } from "@/components/MainHeader/MainHeader";
import type { NoticeBar } from "@/components/NoticeBar/NoticeBar";
import { FRIDGE_HREF, MAIN_TABS, NOTIFICATIONS_HREF, SETTINGS_HREF } from "@/lib/navigation";
import { useNoticeBarQuery } from "@/lib/queries/notifications";

/** 미리보기가 직접 넘기는 알림 띠 값. 알림 화면 주소는 이 헤더가 붙인다 */
export type TabScreenNotice = Omit<ComponentProps<typeof NoticeBar>, "href" | "className">;

type TabScreenHeaderProps = {
  /** 지금 탭 주소(MAIN_TABS 중 하나) */
  activeHref: string;
  /** 미리보기에서 직접 넘기는 알림. 넘기면 알림 요약(API 43)을 부르지 않는다 */
  notice?: TabScreenNotice;
  /** false면 알림 요약을 부르지 않는다(알림 없이 그리는 미리보기). 기본 true */
  fetchNotice?: boolean;
  /** 화면 전체를 스켈레톤으로 그릴 때 알림 띠도 스켈레톤으로 둔다(알림 요약은 부르지 않음) */
  isNoticeLoading?: boolean;
};

/**
 * 상단 탭 화면 5개(냉장고·영수증·레시피·식단표·장바구니)가 같이 쓰는 메인 헤더.
 * 탭 목록, 로고(냉장고로 이동)·설정·알림 주소, 알림 띠 데이터(API 43)를 여기서 채우고, 화면은 지금 탭과 로딩 여부만 넘긴다.
 * 헤더 동작을 바꿀 때는 이 파일만 고친다.
 */
export function TabScreenHeader({
  activeHref,
  notice,
  fetchNotice = true,
  isNoticeLoading = false,
}: TabScreenHeaderProps) {
  const noticeBar = useNoticeBarQuery({
    enabled: fetchNotice && notice === undefined && !isNoticeLoading,
  });
  const bannerNotice = notice ?? noticeBar.notice;

  return (
    <MainHeader
      tabs={MAIN_TABS}
      activeHref={activeHref}
      settingsHref={SETTINGS_HREF}
      homeHref={FRIDGE_HREF}
      notice={bannerNotice && { ...bannerNotice, href: NOTIFICATIONS_HREF }}
      isNoticeLoading={isNoticeLoading || noticeBar.isLoading}
    />
  );
}
