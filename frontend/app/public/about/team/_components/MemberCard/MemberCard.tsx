import { AltArrowRightIcon } from "@solar-icons/react/linear";

import { Badge } from "@/components/Badge/Badge";

import type { TeamMember } from "../../_lib/team";

import styles from "./MemberCard.module.css";

/**
 * 피그마 팀원 카드(6602:7236). 이름 두 글자 원, 이름·GitHub 아이디, 역할 배지(파랑=맡은 역할, 회색=분야), 오른쪽 화살표.
 * 카드 전체가 GitHub 프로필 링크라 새 창으로 연다
 */
export function MemberCard({ member }: { member: TeamMember }) {
  return (
    <a
      href={`https://github.com/${member.github}`}
      target="_blank"
      rel="noopener noreferrer"
      className={styles.card}
    >
      <span className={styles.avatar} aria-hidden="true">
        {member.initials}
      </span>
      <span className={styles.info}>
        <span className={styles.nameRow}>
          <strong className={styles.name}>{member.name}</strong>
          <span className={styles.github}>@{member.github}</span>
        </span>
        <span className={styles.roles}>
          {member.roles.map((role) => (
            <Badge key={role.label} tone={role.kind === "role" ? "primary" : "neutral"}>
              {role.label}
            </Badge>
          ))}
        </span>
      </span>
      <AltArrowRightIcon className={styles.arrow} aria-hidden="true" />
      <span className={styles.srOnly}>GitHub 프로필, 새 창에서 열림</span>
    </a>
  );
}
