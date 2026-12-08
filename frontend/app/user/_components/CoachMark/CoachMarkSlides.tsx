import type { CSSProperties, ReactNode } from "react";
import Image from "next/image";

import { AddIcon, BoltIcon } from "@solar-icons/react/linear";
import {
  CalendarIcon,
  ChefHatIcon,
  CodeScanIcon,
  CursorIcon,
  ScannerIcon,
} from "@solar-icons/react/outline";

import { NoticeBar } from "@/components/NoticeBar/NoticeBar";
import { cx } from "@/lib/cx";
import { NOTIFICATIONS_HREF } from "@/lib/navigation";

import {
  type CoachMarkSceneName,
  FRIDGE_ROWS,
  SAMPLE_NOTICE,
  SceneGenerators,
  SceneIngredientRow,
  SceneMonthSummary,
  SceneToolRow,
} from "./CoachMarkScenes";

import styles from "./CoachMarkSlides.module.css";

/** 번호별 안내가 모두 올라오는 데 걸리는 시간(냉장고·영수증·레시피 공통) */
const RISE_TOTAL_S = 1.8;
/** 첫 안내가 올라오기 시작하는 때. 화면이 밀려오는(0.35초) 중간쯤부터 올라와 두 움직임이 한꺼번에 겹치지 않게 한다 */
const RISE_START_S = 0.15;
/** 안내 하나가 올라오는 시간. 다음 번호는 전체 1.8초 안에 끝나도록 간격을 두고 이어서 올라온다 */
const RISE_DURATION_S = 0.7;
/** 피그마 코치 마크 프레임 폭. 좌표는 이 폭 기준이고, 오른쪽·가운데에 붙는 것은 화면 폭에 맞춰 옮긴다 */
const FRAME_WIDTH = 360;

export type CoachMarkSlide = {
  id: "start" | "fridge" | "receipt" | "recipe";
  /** 딤 아래 앱 화면. 시작 화면은 냉장고 화면 위에 뜬다 */
  scene: CoachMarkSceneName;
  /** 스크린 리더가 읽는 화면 이름 */
  label: string;
  content: ReactNode;
};

/**
 * 판 안 위치. 피그마 코치 마크 프레임(폭 360) 좌표를 넘긴다. 세로는 묶음(RiseGroup)이 실제 자리에 맞춰 함께 옮기고,
 * 가로는 붙는 쪽을 고른다. left: 왼쪽에서 x / right: 오른쪽 끝에서 (360 - x) / center: 가운데 기준
 */
type Anchor = "left" | "right" | "center";

function at(x: number, y: number, anchor: Anchor = "left"): CSSProperties {
  const left =
    anchor === "left"
      ? `${x}px`
      : anchor === "right"
        ? `calc(100% - ${FRAME_WIDTH - x}px)`
        : `calc(50% + ${x - FRAME_WIDTH / 2}px)`;
  return { "--x": left, "--y": `${y}px` } as CSSProperties;
}

/**
 * 번호 하나(강조 영역 + 연결선 + 안내)를 묶는다.
 * - 자리: target(배경 화면 안 CSS 선택자)의 실제 위쪽이 피그마의 targetY와 다른 만큼 묶음 전체를 위아래로 옮긴다
 *   (CoachMark useStageLayout). "bottom"은 화면 아래 끝 기준(피그마 800).
 * - 움직임: 화면이 보일 때마다 1번부터 차례로 아래에서 올라오고, 마지막 번호까지 RISE_TOTAL_S 안에 끝난다
 */
function RiseGroup({
  order,
  total,
  target,
  targetY,
  children,
}: {
  order: number;
  total: number;
  target: string;
  targetY: number;
  children: ReactNode;
}) {
  const step = total > 1 ? (RISE_TOTAL_S - RISE_START_S - RISE_DURATION_S) / (total - 1) : 0;
  const timing = {
    "--rise-delay": `${RISE_START_S + order * step}s`,
    "--rise-duration": `${RISE_DURATION_S}s`,
  } as CSSProperties;
  return (
    <div className={styles.group} style={timing} data-coach-target={target} data-coach-y={targetY}>
      {children}
    </div>
  );
}

/** 배경 화면에 data-coach-anchor로 표시한 자리 */
function anchorOf(name: string) {
  return `[data-coach-anchor="${name}"]`;
}

/** 실제 화면 모양을 흉내 낸 강조 영역. 누를 수도 읽을 수도 없게 한다(안내 문구만 읽는다) */
function Highlight({
  className,
  style,
  ring = "inside",
  children,
}: {
  className: string;
  style: CSSProperties;
  ring?: "inside" | "outside" | "none";
  children?: ReactNode;
}) {
  return (
    <div
      className={cx(styles.at, ring !== "none" && styles.ring, className)}
      data-ring={ring === "outside" ? "outside" : undefined}
      style={style}
      inert
      aria-hidden="true"
    >
      {children}
    </div>
  );
}

type Placement = { x: number; y: number; anchor?: Anchor };

/** 피그마 코치 마크/안내: 파란 라벨 + 흰 설명(줄바꿈은 \n) */
function Callout({ x, y, anchor, label, text }: Placement & { label: string; text: string }) {
  return (
    <div className={cx(styles.at, styles.callout)} style={at(x, y, anchor)}>
      <span className={styles.calloutLabel}>{label}</span>
      <p className={styles.calloutText}>{text}</p>
    </div>
  );
}

/** 안내와 강조 영역을 잇는 선(피그마 "연결선 - …" 레이어를 내보낸 SVG). 이어진 둘과 같은 쪽에 붙인다 */
function Line({
  name,
  x,
  y,
  anchor,
  width,
  height,
}: Placement & { name: string; width: number; height: number }) {
  return (
    <Image
      loading="eager"
      src={`/images/coach-mark/line-${name}.svg`}
      alt=""
      width={width}
      height={height}
      className={styles.at}
      style={at(x, y, anchor)}
      draggable={false}
    />
  );
}

/** 피그마 닫기 안내: 닫기 버튼 아래 "사용 가이드를 닫을 수 있습니다"(시작·마지막 화면). 닫기처럼 오른쪽에 붙는다 */
function CloseHint() {
  return (
    <p className={cx(styles.at, styles.closeHint)} style={at(159, 54, "right")}>
      사용 가이드를 닫을 수 있습니다
    </p>
  );
}

const FAB_ITEMS = [
  { label: "영수증", icon: <ScannerIcon /> },
  { label: "식단표", icon: <CalendarIcon /> },
  { label: "커스텀", icon: <CodeScanIcon /> },
  { label: "레시피", icon: <ChefHatIcon /> },
  { label: "빠른 사용", icon: <BoltIcon /> },
] as const;

/** 시작 코치 마크-안내(6472:8995): 냉장고 화면 위 가운데에 스와이프 안내. 커서가 2초마다 왼쪽으로 미끄러진다 */
const START_CONTENT = (
  <>
    <CloseHint />
    <div
      className={cx(styles.at, styles.swipe)}
      style={at(90.5, 368.95, "center")}
      aria-hidden="true"
    >
      <Image
        loading="eager"
        src="/images/coach-mark/swipe.svg"
        alt=""
        width={177}
        height={22}
        className={styles.swipeArrow}
        draggable={false}
      />
      <span className={styles.cursor}>
        <CursorIcon />
      </span>
    </div>
    <p className={cx(styles.at, styles.swipeHint)} style={at(42, 407, "center")}>
      좌우로 스와이프 하여 사용 가이드를 탐색해 주세요
    </p>
  </>
);

/**
 * 냉장고 코치 마크-안내(6472:8908): 알림 → 재료 추가 → 재료 정보 → 빠른 이동.
 * 더하기는 실제 화면에서 피그마보다 11 오른쪽(44 칸을 오른쪽 끝에 붙임)이라 그 묶음의 가로 좌표에 11을 더했다.
 * 빠른 이동 버튼은 아직 실제 냉장고에 없어 화면 아래 끝 기준으로 둔다
 */
const FRIDGE_CONTENT = (
  <>
    <RiseGroup order={0} total={4} target={`a[href="${NOTIFICATIONS_HREF}"]`} targetY={58}>
      <Highlight className={styles.notice} style={at(16, 58)}>
        <NoticeBar {...SAMPLE_NOTICE} />
      </Highlight>
      <Line name="fridge-notice" x={72} y={90} width={42} height={40} />
      <Callout
        x={28}
        y={110}
        label="알림"
        text={"소비기한이 임박한 재료를\n알림으로 먼저 알려드려요"}
      />
    </RiseGroup>

    <RiseGroup order={1} total={4} target={anchorOf("fridge-add")} targetY={385}>
      <Highlight className={styles.addButton} style={at(311, 384, "right")}>
        <AddIcon strokeWidth={1.8} />
      </Highlight>
      <Line name="fridge-add" x={247} y={363} anchor="right" width={93} height={28} />
      <Callout
        x={179}
        y={355}
        anchor="right"
        label="재료 추가"
        text={"+ 버튼으로 재료를\n직접 추가할 수 있어요"}
      />
    </RiseGroup>

    <RiseGroup order={2} total={4} target={anchorOf("fridge-row")} targetY={489}>
      <Highlight className={styles.ingredient} style={at(6, 489)}>
        <SceneIngredientRow row={FRIDGE_ROWS[0]} />
      </Highlight>
      <Line name="fridge-row" x={76} y={553} width={46} height={35} />
      <Callout
        x={8}
        y={568}
        label="재료 정보"
        text={"보관 위치·소비기한·남은 용량을\n재료마다 한눈에 확인해요"}
      />
    </RiseGroup>

    <RiseGroup order={3} total={4} target="bottom" targetY={0}>
      <Highlight className={styles.fab} style={at(264, 600, "right")} ring="none">
        {FAB_ITEMS.map((item) => (
          <span key={item.label} className={styles.fabItem}>
            {item.icon}
            {item.label}
          </span>
        ))}
      </Highlight>
      <Line name="fridge-fab" x={203} y={699} anchor="right" width={80} height={12} />
      <Callout
        x={135}
        y={691}
        anchor="right"
        label="빠른 이동"
        text={"자주 쓰는 기능으로\n바로 이동할 수 있어요"}
      />
    </RiseGroup>
  </>
);

/** 영수증 코치 마크-안내(6472:9043): 영수증 촬영 → 소비 패턴 → 월별 식비 */
const RECEIPT_CONTENT = (
  <>
    <RiseGroup order={0} total={3} target={anchorOf("receipt-scan")} targetY={182}>
      <Highlight className={styles.scan} style={at(16, 182)}>
        <span className={styles.scanLabel}>쉽고 빠르게 재료 담기</span>
        <span className={styles.scanTitle}>영수증으로 재료 등록 하기</span>
        <Image
          loading="eager"
          src="/images/receipt/scan-camera.webp"
          alt=""
          width={63}
          height={63}
          className={styles.scanImage}
        />
      </Highlight>
      <Line name="receipt-scan" x={233} y={152} width={73} height={36} />
      <Callout x={24} y={114} label="영수증 촬영" text="영수증을 찍으면 재료가 바로 등록돼요" />
    </RiseGroup>

    <RiseGroup order={1} total={3} target={anchorOf("receipt-pattern")} targetY={357}>
      <Highlight className={styles.pattern} style={at(16, 349)}>
        <SceneToolRow
          icon="/images/receipt/pattern-sparkle.svg"
          name="소비 패턴 확인하기"
          button="확인하기"
          tone="soft"
        />
      </Highlight>
      {/* 오른쪽 "확인하기" 쪽 안내라 오른쪽에 붙인다 */}
      <Line name="receipt-pattern" x={263} y={393} anchor="right" width={42} height={39} />
      <Callout
        x={195}
        y={412}
        anchor="right"
        label="소비 패턴"
        text={"내 식비를 분석해\n소비 패턴을 알려드려요"}
      />
    </RiseGroup>

    <RiseGroup order={2} total={3} target={anchorOf("receipt-month")} targetY={509}>
      <Highlight className={styles.month} style={at(8, 501)} ring="outside">
        <SceneMonthSummary />
      </Highlight>
      <Line name="receipt-month" x={77} y={582} width={46} height={43} />
      <Callout
        x={9}
        y={605}
        label="월별 식비"
        text={"그 달의 영수증 목록과\n쓴 식비를 한눈에 확인해요"}
      />
    </RiseGroup>
  </>
);

/** 레시피 코치 마크-안내(6472:9148): 레시피 생성 → 금주의 레시피 */
const RECIPE_CONTENT = (
  <>
    <CloseHint />
    <RiseGroup order={0} total={2} target={anchorOf("recipe-generate")} targetY={294}>
      <Highlight className={styles.generators} style={at(16, 294)} ring="none">
        <SceneGenerators cardClassName={cx(styles.ring, styles.generator)} />
      </Highlight>
      <Line name="recipe-generate" x={240} y={258} width={66} height={42} />
      <Callout
        x={16}
        y={200}
        label="레시피 생성"
        text={"빠른 레시피는 냉장고 재료로 바로,\n커스텀 레시피는 내 취향에 맞춰 만들어요"}
      />
    </RiseGroup>

    <RiseGroup order={1} total={2} target={anchorOf("recipe-weekly")} targetY={678}>
      <Highlight className={styles.weekly} style={at(8, 670)}>
        금주의 레시피
      </Highlight>
      <Line name="recipe-weekly" x={109} y={686} width={22} height={12} />
      <Callout
        x={129}
        y={678}
        label="금주의 레시피"
        text={"사용자들끼리 좋은 레시피를\n공유하고 함께 볼 수 있어요"}
      />
    </RiseGroup>
  </>
);

/** 보이는 순서: 시작 → 냉장고 → 영수증 → 레시피 */
export const COACH_MARK_SLIDES: readonly CoachMarkSlide[] = [
  { id: "start", scene: "fridge", label: "사용 가이드 시작", content: START_CONTENT },
  { id: "fridge", scene: "fridge", label: "냉장고", content: FRIDGE_CONTENT },
  { id: "receipt", scene: "receipt", label: "영수증", content: RECEIPT_CONTENT },
  { id: "recipe", scene: "recipe", label: "레시피", content: RECIPE_CONTENT },
];
