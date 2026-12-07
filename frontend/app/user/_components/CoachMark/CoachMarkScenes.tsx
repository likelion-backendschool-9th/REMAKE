import Image from "next/image";

import {
  AddIcon,
  AltArrowDownIcon,
  AltArrowRightIcon,
  ArrowRightIcon,
} from "@solar-icons/react/linear";

import { Chip } from "@/components/Chip/Chip";
import { ExpiryLabel, type ExpiryStatus } from "@/components/ExpiryLabel/ExpiryLabel";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { MainHeader } from "@/components/MainHeader/MainHeader";
import { cx } from "@/lib/cx";
import { type CategoryCode, getIngredientImage } from "@/lib/ingredients";
import { MAIN_TABS, NOTIFICATIONS_HREF, SETTINGS_HREF } from "@/lib/navigation";

import styles from "./CoachMarkScenes.module.css";

export type CoachMarkSceneName = "fridge" | "receipt" | "recipe";

/**
 * 사용 가이드 딤 아래에 깔리는 앱 화면. dev의 실제 냉장고(FridgeContainer)·영수증(ReceiptsContainer)·
 * 레시피(RecipesContainer) 화면과 같은 레이아웃·여백으로 그린다(데이터는 보여 주기용). 헤더는 실제 MainHeader를 쓴다.
 * 번호별 안내는 여기 data-coach-anchor를 단 자리를 재서 붙는다(CoachMark useStageLayout).
 * 보여 주기용이라 누를 수 없고 스크린 리더도 읽지 않는다(CoachMark가 inert·aria-hidden으로 감싼다).
 */
export function CoachMarkScene({ scene }: { scene: CoachMarkSceneName }) {
  return (
    <div className={styles.scene} data-scene={scene}>
      <MainHeader
        tabs={MAIN_TABS}
        activeHref={ACTIVE_HREF[scene]}
        settingsHref={SETTINGS_HREF}
        notice={SAMPLE_NOTICE}
      />
      {scene === "fridge" && <FridgeScene />}
      {scene === "receipt" && <ReceiptScene />}
      {scene === "recipe" && <RecipeScene />}
    </div>
  );
}

const ACTIVE_HREF: Record<CoachMarkSceneName, string> = {
  fridge: "/user/fridge/ingredients",
  receipt: "/user/receipt/receipts",
  recipe: "/user/recipe/saved-recipes",
};

/** 헤더 알림 띠(피그마 코치 마크: 당근 임박 + 개수 2). 냉장고 "알림" 강조 영역도 같은 값을 쓴다 */
export const SAMPLE_NOTICE = {
  message: "당근의 소비기한이 임박했어요!",
  unreadCount: 2,
  href: NOTIFICATIONS_HREF,
};

/** 안내가 붙을 자리 표시(CoachMarkSlides RiseGroup의 target과 같은 이름) */
function anchor(name: string) {
  return { "data-coach-anchor": name };
}

const SUMMARY: ReadonlyArray<{ status: ExpiryStatus; label: string; count: number }> = [
  { status: "DANGER", label: "위험", count: 0 },
  { status: "SOON", label: "임박", count: 1 },
  { status: "OK", label: "여유", count: 3 },
];

/** 실제 냉장고처럼 사전에 그림이 있는 재료(우유·굴소스)는 재료 그림, 없으면 카테고리 그림을 쓴다 */
export const FRIDGE_ROWS: ReadonlyArray<{
  name: string;
  category: CategoryCode;
  imageUrl?: string;
  description: string;
  status: ExpiryStatus;
  dDay: string;
}> = [
  { name: "목살", category: "MEAT", description: "냉동실 · 600g", status: "SOON", dDay: "D-4" },
  {
    name: "우유",
    category: "DAIRY_EGG",
    imageUrl: "/images/ingredients/milk.webp",
    description: "냉장실 · 500ml",
    status: "OK",
    dDay: "D-7",
  },
  {
    name: "쪽파",
    category: "VEGETABLE",
    description: "냉장실 · 한 단",
    status: "OK",
    dDay: "D-14",
  },
  {
    name: "굴소스",
    category: "SEASONING",
    imageUrl: "/images/ingredients/oyster_sauce.webp",
    description: "냉장실 · 350ml",
    status: "OK",
    dDay: "D-365",
  },
];

/** 냉장고 재료 행 + 오른쪽 수정 화살표(실제 화면의 44 아이콘 버튼 자리). "재료 정보" 강조 영역도 쓴다 */
export function SceneIngredientRow({ row }: { row: (typeof FRIDGE_ROWS)[number] }) {
  return (
    <div className={styles.ingredientRow}>
      <IngredientRow
        name={row.name}
        imageSrc={getIngredientImage(row.category, row.imageUrl)}
        imageFrame="square"
        description={row.description}
        trailing={<ExpiryLabel status={row.status} text={row.dDay} />}
      />
      <span className={styles.rowEdit}>
        <AltArrowRightIcon />
      </span>
    </div>
  );
}

/** 냉장고 위쪽 꾸밈 그림(FridgeHero와 같은 그림·순서. 위치는 CSS data-decoration) */
const FRIDGE_DECORATIONS = [
  { name: "banana", src: "/images/fridge/banana.webp", size: 220 },
  { name: "apple", src: "/images/fridge/apple.webp", size: 197 },
  { name: "broccoli", src: "/images/fridge/broccoli.webp", size: 57 },
  { name: "ice-large", src: "/images/fridge/ice.webp", size: 98 },
  { name: "ice-small", src: "/images/fridge/ice.webp", size: 58 },
  { name: "garlic", src: "/images/fridge/garlic.webp", size: 30 },
] as const;

/** 냉장고(FridgeContainer·FridgeHero): 위쪽 문구·꾸밈 그림·요약 카드(bg/section) + 아래 흰 목록이 화면 끝까지 */
function FridgeScene() {
  return (
    <div className={styles.fridge}>
      <div className={styles.fridgeHero}>
        <div className={styles.decorations}>
          {FRIDGE_DECORATIONS.map((item) => (
            <Image
              key={item.name}
              loading="eager"
              src={item.src}
              alt=""
              width={item.size}
              height={item.size}
              className={styles.decoration}
              data-decoration={item.name}
            />
          ))}
        </div>
        <div className={styles.fridgeCopy}>
          <p className={styles.fridgeTitle}>
            냉장고에 재료가
            <br />
            4개 있어요
          </p>
          <span className={styles.fridgeLink}>AI를 사용해 레시피 생성하기</span>
        </div>
        <div className={styles.summary}>
          {SUMMARY.map((cell) => (
            <span key={cell.status} className={styles.summaryCell}>
              <span className={styles.summaryLabel}>
                <span className={styles.summaryDot} data-status={cell.status} />
                {cell.label}
              </span>
              <span className={styles.summaryCount}>{cell.count}</span>
            </span>
          ))}
        </div>
      </div>

      <div className={styles.fridgePanel}>
        <div className={styles.fridgeTitleRow}>
          <p className={styles.fridgeListTitle}>
            <span className={styles.danger}>2개</span>의 위험 재료
          </p>
          <span className={styles.fridgeAdd} {...anchor("fridge-add")}>
            <AddIcon strokeWidth={1.8} />
          </span>
        </div>
        <div className={styles.chips}>
          <Chip isSelected={false} tabIndex={-1}>
            재료 위치
          </Chip>
          <Chip isSelected={false} tabIndex={-1}>
            재료 종류
          </Chip>
        </div>
        <div className={styles.fridgeRows}>
          {FRIDGE_ROWS.map((row, index) => (
            <div key={row.name} {...(index === 0 ? anchor("fridge-row") : {})}>
              <SceneIngredientRow row={row} />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

/** 영수증 도구 카드 한 줄(아이콘 원 + 이름 + 오른쪽 작은 버튼). "소비 패턴" 강조 영역도 쓴다 */
export function SceneToolRow({
  icon,
  name,
  button,
  tone,
}: {
  icon: string;
  name: string;
  button: string;
  tone?: "soft";
}) {
  return (
    <div className={styles.toolRow}>
      <span className={styles.toolName}>
        <span className={styles.toolIcon}>
          <Image loading="eager" src={icon} alt="" width={22} height={22} />
        </span>
        {name}
      </span>
      <span className={styles.toolButton} data-tone={tone}>
        {button}
      </span>
    </div>
  );
}

/** 영수증 월·합계·평균 차이. "월별 식비" 강조 영역도 쓴다 */
export function SceneMonthSummary() {
  return (
    <div className={styles.monthSummary}>
      <span className={styles.monthLabel}>
        26년 11월 영수증
        <AltArrowDownIcon />
      </span>
      <span className={styles.monthTotal}>
        214,500<span className={styles.monthUnit}>원</span>
      </span>
      <span className={styles.monthAverage}>
        내 평균보다 <span className={styles.danger}>25,000원</span> 더 썼어요
      </span>
    </div>
  );
}

const RECEIPTS = [
  { store: "CU", name: "CU 편의점 연신내점", meta: "11월 18일(금) 식재료 12개", price: "98,500원" },
  {
    store: "GS25",
    name: "GS25 편의점 연신내점",
    meta: "11월 16일(금) 식재료 4개",
    price: "52,000원",
  },
] as const;

/** 영수증(ReceiptsContainer): 촬영 카드·도구 카드(#EEEFF1 쪽 bg/section) + 흰 전체 영수증 */
function ReceiptScene() {
  return (
    <div className={styles.receipt}>
      <div className={styles.receiptTop}>
        <div className={styles.receiptScan} {...anchor("receipt-scan")}>
          <span className={styles.receiptScanLabel}>쉽고 빠르게 재료 담기</span>
          <span className={styles.receiptScanTitle}>영수증으로 재료 등록 하기</span>
          <Image
            loading="eager"
            src="/images/receipt/scan-camera.webp"
            alt=""
            width={63}
            height={63}
            className={styles.receiptScanImage}
          />
        </div>
        <div className={styles.receiptTools}>
          <SceneToolRow
            icon="/images/receipt/upload-album.svg"
            name="영수증 이미지 업로드"
            button="첨부하기"
          />
          <div {...anchor("receipt-pattern")}>
            <SceneToolRow
              icon="/images/receipt/pattern-sparkle.svg"
              name="소비 패턴 확인하기"
              button="확인하기"
              tone="soft"
            />
          </div>
          <p className={styles.retention}>영수증은 구매일로부터 6개월 동안 보관돼요</p>
        </div>
      </div>

      <div className={styles.receiptList}>
        <div {...anchor("receipt-month")}>
          <SceneMonthSummary />
        </div>
        <div className={styles.week}>
          <div className={styles.weekHead}>
            <span className={styles.weekName}>
              11월 4주차<span className={styles.weekRange}>11월 22일~11월 29일</span>
            </span>
            <span className={styles.weekRange}>149,500원</span>
          </div>
          <div className={styles.receiptRows}>
            {RECEIPTS.map((receipt) => (
              <div key={receipt.store} className={styles.receiptRow}>
                <span className={styles.store} data-store={receipt.store}>
                  {receipt.store}
                </span>
                <span className={styles.receiptText}>
                  <span className={styles.receiptName}>{receipt.name}</span>
                  <span className={styles.receiptMeta}>{receipt.meta}</span>
                </span>
                <span className={styles.receiptPrice}>{receipt.price}</span>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}

/** 레시피 생성 카드 두 개(빠른·커스텀, 사이 6). 배경과 "레시피 생성" 강조 영역이 함께 쓴다 */
export function SceneGenerators({
  className,
  cardClassName,
}: {
  className?: string;
  cardClassName?: string;
}) {
  return (
    <div className={cx(styles.generators, className)}>
      <GeneratorCard kind="quick" className={cardClassName} />
      <GeneratorCard kind="custom" className={cardClassName} />
    </div>
  );
}

function GeneratorCard({ kind, className }: { kind: "quick" | "custom"; className?: string }) {
  const isQuick = kind === "quick";
  return (
    <div className={cx(styles.generator, className)} data-kind={kind}>
      <span className={styles.generatorLabel}>
        {isQuick ? "빠른 레시피 생성" : "커스텀 레시피 생성"}
      </span>
      <span className={styles.generatorTitle}>
        {isQuick ? "냉장고 재료 기반으로" : "사용자 취향 기반으로"}
        <br />
        레시피 생성하기
      </span>
      <span className={styles.generatorArrow}>
        <ArrowRightIcon strokeWidth={2} />
      </span>
    </div>
  );
}

const WEEKLY = [
  {
    rank: 1,
    title: "핫 치킨 치즈 포케",
    image: "/images/recipe/sample-poke.webp",
    summary: "미역 · 냉동 만두",
  },
  {
    rank: 2,
    title: "계란 올리브 샌드위치",
    image: "/images/recipe/sample-sandwich.webp",
    summary: "토스트 · 계란",
  },
  {
    rank: 3,
    title: "오픈! 전남친 토스트",
    image: "/images/recipe/sample-toast.webp",
    summary: "토스트 · 계란",
  },
] as const;

/** 레시피(RecipesContainer): 빠른/커스텀 + 금주의 레시피(WeeklyTopSection). 그 아래는 흰 바탕 */
function RecipeScene() {
  return (
    <div className={styles.recipe}>
      <div className={styles.recipeHero}>
        <div className={styles.recipeHeroBackground}>
          <span className={styles.recipeGlowLeft} />
          <span className={styles.recipeGlowRight} />
        </div>
        <p className={styles.recipeEyebrow}>소중한 시간을 아낄 수 있도록</p>
        <p className={styles.recipeTitle}>레시피를 만들어 드릴게요</p>
        <div {...anchor("recipe-generate")} className={styles.recipeGenerators}>
          <SceneGenerators />
        </div>
      </div>

      <div className={styles.weekly}>
        <div className={styles.weeklyHead}>
          <p className={styles.weeklyTitle} {...anchor("recipe-weekly")}>
            금주의 레시피
          </p>
          <span className={styles.weeklyMore}>전체 보기</span>
        </div>
        <div className={styles.weeklyCards}>
          {WEEKLY.map((recipe) => (
            <span key={recipe.rank} className={styles.weeklyCard}>
              <span className={styles.weeklyPhoto}>
                <Image loading="eager" src={recipe.image} alt="" width={140} height={140} />
                <span className={styles.weeklyMedal}>{recipe.rank}</span>
              </span>
              <span className={styles.weeklyName}>{recipe.title}</span>
              <span className={styles.weeklyIngredients}>
                {recipe.summary}
                <span>+3</span>
              </span>
            </span>
          ))}
        </div>
      </div>
    </div>
  );
}
