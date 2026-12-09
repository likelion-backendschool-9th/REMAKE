// About us(/public/about/team) 화면 내용. 팀원·역할이 바뀌면 여기만 고친다

/** 하단 "GitHub 이동하기"가 여는 저장소 */
export const REPO_URL = "https://github.com/likelion-backendschool-9th/REMAKE";

/** 프로젝트 소개 아래 주요 기능 세 줄(피그마 About us > 주요 기능) */
export const FEATURES = [
  "영수증을 찍어 재료를 한 번에 등록",
  "냉장고 재료로 AI 레시피·식단표 만들기",
  "소비기한 알림과 나의 소비 패턴 확인",
] as const;

/** role=맡은 역할(파랑 배지), area=분야(회색 배지) */
export type MemberRole = { label: string; kind: "role" | "area" };

export type TeamMember = {
  name: string;
  /** 원 안에 보이는 이름 두 글자 */
  initials: string;
  /** GitHub 아이디. 카드가 https://github.com/{아이디}를 연다 */
  github: string;
  roles: readonly MemberRole[];
};

const role = (label: string): MemberRole => ({ label, kind: "role" });
const area = (label: string): MemberRole => ({ label, kind: "area" });

/** 피그마 About us > 팀원 목록 순서 */
export const TEAM_MEMBERS: readonly TeamMember[] = [
  {
    name: "이준호",
    initials: "준호",
    github: "JUNHORANG",
    roles: [role("PO"), role("FE 리드"), area("Design"), area("Fullstack")],
  },
  {
    name: "김종수",
    initials: "종수",
    github: "ggwg1121",
    roles: [role("CTO"), role("BE 리드"), area("Backend")],
  },
  {
    name: "한윤수",
    initials: "윤수",
    github: "Yunsu0407",
    roles: [role("DevOps"), area("Backend")],
  },
  {
    name: "이상호",
    initials: "상호",
    github: "DavidLee534",
    roles: [role("SCM"), area("Fullstack")],
  },
  { name: "최유리", initials: "유리", github: "ureeStar", roles: [role("PM"), area("Fullstack")] },
  {
    name: "김재연",
    initials: "재연",
    github: "jykim78982",
    roles: [role("QA"), area("Fullstack")],
  },
  { name: "이동준", initials: "동준", github: "dongjun1580", roles: [area("Backend")] },
];
