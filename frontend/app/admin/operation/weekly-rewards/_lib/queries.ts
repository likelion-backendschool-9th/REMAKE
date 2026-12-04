// 주간 랭킹·보상 조회(API 71). week는 주소(?week=)에 두고, 값이 바뀌면 다른 쿼리 키로 받아 캐시가 섞이지 않게 한다.

import { useQuery } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

import type { RewardHistory, WeeklyReward, WeeklyRewardTop } from "./weekly-rewards";

type AdminWeeklyRewards = components["schemas"]["AdminWeeklyRewards"];

export const adminWeeklyRewardKeys = {
  all: ["admin", "weekly-rewards"] as const,
  week: (week: string | undefined) => ["admin", "weekly-rewards", week ?? "last"] as const,
};

/** 주간 랭킹·보상. week가 없으면 서버가 지난주를 준다 */
export function useAdminWeeklyRewardsQuery(week: string | undefined) {
  return useQuery({
    queryKey: adminWeeklyRewardKeys.week(week),
    queryFn: async (): Promise<{
      weeks: string[];
      week: WeeklyReward;
      history: RewardHistory[];
    }> => {
      const data = unwrap(
        await api.GET("/api/v1/admin/weekly-rewards", {
          params: { query: week ? { week } : {} },
        }),
      );
      return toWeeklyRewards(data);
    },
  });
}

function toWeeklyRewards(data: AdminWeeklyRewards) {
  return {
    weeks: data.weeks,
    week: toWeeklyReward(data.week),
    history: data.history.map((entry): RewardHistory => ({
      weekStart: entry.weekStart,
      totalReward: entry.totalReward,
      winners: entry.winners.map((winner) => ({
        rank: winner.rank,
        userId: winner.userId,
      })),
    })),
  };
}

function toWeeklyReward(week: AdminWeeklyRewards["week"]): WeeklyReward {
  return {
    weekStart: week.weekStart,
    weekEnd: week.weekEnd,
    grantedAt: week.grantedAt,
    top: week.top.map((item): WeeklyRewardTop => ({
      rank: item.rank,
      sharedRecipeId: item.sharedRecipeId,
      title: item.title,
      saveCount: item.saveCount,
      authorId: item.authorId,
      reward: item.reward,
      granted: item.granted,
    })),
  };
}
