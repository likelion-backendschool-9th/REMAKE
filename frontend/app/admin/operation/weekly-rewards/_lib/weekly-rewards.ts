/** 화면·미리보기용 주간 랭킹·보상 모양. API 응답을 이 형태로 바꾼다 */

export type WeeklyRewardTop = {
  rank: number;
  sharedRecipeId: number;
  /** 작성자가 삭제한 글이면 null */
  title: string | null;
  saveCount: number;
  authorId: number;
  reward: number;
  granted: boolean;
};

export type WeeklyReward = {
  weekStart: string;
  weekEnd: string;
  /** 첫 지급 시각. 없으면 null/undefined */
  grantedAt?: string | null;
  top: WeeklyRewardTop[];
};

export type RewardHistory = {
  weekStart: string;
  winners: { rank: number; userId: number }[];
  totalReward: number;
};

/**
 * 미리보기(app/dev)용. 여러 주를 weeksData에 한꺼번에 둔다.
 * 실제 API 연동은 Screen이 weeks·week·history를 Container에 따로 넘긴다.
 */
export type WeeklyRewardsData = {
  weeks: string[];
  weeksData: WeeklyReward[];
  history: RewardHistory[];
};
