"use client";

import Image from "next/image";

import { CheckIcon } from "@solar-icons/react/linear";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { ButtonLink } from "@/components/Button/ButtonLink";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { useGoBack } from "@/hooks/useGoBack";

import { FEATURES, REPO_URL, TEAM_MEMBERS } from "../../_lib/team";
import { MemberCard } from "../MemberCard/MemberCard";

import styles from "./AboutTeamContainer.module.css";

/**
 * 피그마 디자인 > About us(6602:7254). 오픈 그래프 이미지, 프로젝트 소개, 팀원 카드 7장, 아래 "GitHub 이동하기".
 * 로그인 없이 여는 공개 페이지라 ←는 이전 화면, 이 탭에 기록이 없으면 첫 화면(/, 로그인 상태에 따라 로그인·냉장고)으로 간다
 */
export function AboutTeamContainer() {
  const goBack = useGoBack("/");

  return (
    <>
      <SubHeader title="About us" onBack={goBack} />
      <main className={styles.main}>
        <div className={styles.hero}>
          <Image
            src="/images/og-image.jpg"
            alt="리메이크, 당신에게 딱 맞춘 AI 냉장고 비서"
            fill
            sizes="(max-width: 480px) calc(100vw - 2rem), 448px"
            priority
            className={styles.heroImage}
          />
        </div>

        <section className={styles.section} aria-labelledby="about-project-title">
          <h2 id="about-project-title" className={styles.title}>
            프로젝트 소개
          </h2>
          <p className={styles.description}>
            리메이크는 냉장고 속 재료를 관리해 주는 AI 냉장고 비서예요. 영수증을 찍으면 재료가
            냉장고에 등록되고, 소비기한이 다가오는 재료로 AI가 레시피와 식단표를 만들어 줘요. 버리는
            식재료를 줄이는 것이 목표예요.
          </p>
          <ul className={styles.features}>
            {FEATURES.map((feature) => (
              <li key={feature} className={styles.feature}>
                <CheckIcon className={styles.check} aria-hidden="true" />
                {feature}
              </li>
            ))}
          </ul>
        </section>

        <section className={styles.section} aria-labelledby="about-team-title">
          <h2 id="about-team-title" className={styles.title}>
            팀원 소개
            <span className={styles.count}>
              {TEAM_MEMBERS.length}
              <span className={styles.srOnly}>명</span>
            </span>
          </h2>
          <ul className={styles.members}>
            {TEAM_MEMBERS.map((member) => (
              <li key={member.github}>
                <MemberCard member={member} />
              </li>
            ))}
          </ul>
        </section>
      </main>
      <BottomBar>
        <ButtonLink href={REPO_URL} target="_blank">
          GitHub 이동하기
        </ButtonLink>
      </BottomBar>
    </>
  );
}
