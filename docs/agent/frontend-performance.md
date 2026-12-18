# Frontend Performance and Caching Rules

Rules for agents changing `frontend/`. They cover six areas: initial load, perceived speed, caching, events, large lists, and media and bundle. Each area is written for this project's structure:

- The browser calls the Spring API through TanStack Query.
- There are no Server Actions and no server-side backend calls ([blueprint](../../frontend/blueprint.md) §1, §5).
- Next's fetch cache does not apply to backend data.

The short form of these rules is in blueprint §5 (data) and §12 (performance). This file adds the reasons, examples, and review checklists.

Korean translation for developers: [`docs/developer/frontend-performance.md`](../developer/frontend-performance.md)

Measure before and after every performance change (§7).

## 1. Initial load and rendering (code splitting and streaming)

### When to use

- **Server and Client Components**: keep `page.tsx` and layouts as Server Components. `page.tsx` exports `metadata` and renders one client container. Put `"use client"` on that container or lower.
- **`next/dynamic`**: load with `next/dynamic` (`ssr: false`) or `import()` any code that is not visible on first paint and runs only after a user action or a rare condition. Examples: modals, bottom-sheet contents, coach marks, flows started by a button (`QuickRecipeFlow`, `CoachMark`), and libraries used after an action (`heic-to`).
- **Deploy safety**: wrap every `next/dynamic` loader in `reloadOnImportError` (`app/_lib/lazy-import.ts`). After a Blue/Green deploy the old slot is gone, so a screen left open requests old chunk URLs that now return 404. Next recovers page navigation with a reload but not lazy loads, and "다시 시도하기" on `app/error.tsx` requests the same URL again. The wrapper reloads the page once; if it fails again within 10 s, or the device is offline, it throws to the error boundary. `pnpm lint` enforces this: a `dynamic(...)` call whose first argument is not `reloadOnImportError(...)` is an error (`no-restricted-syntax` in `eslint.config.mjs`).
- **`<Suspense>`**: wrap components that read `usePathname`, `useSearchParams`, or other request-time values in `<Suspense>`. `cacheComponents` requires it. See `app/user/layout.tsx`.
- **Loading UI**: data is fetched in the browser, so the screen draws its own `Skeleton` (`app/_components/Skeleton`) while `query.isPending`. Add a route `loading.tsx` only when the segment itself waits on the server. Today only two admin routes have one.
- **Data behind the first large text**: a query sends its request only after hydration (in an effect), so text that waits for it becomes the LCP and waits for hydration plus one round trip. When one query feeds such text on a whole group of screens, start it when the app modules load, before hydration. A page or component module is too late: it is evaluated during hydration. `prefetchNoticeSummaryOnFirstLoad` (`app/_lib/early-notice-summary.ts`, called at module scope in `app/_providers/app-providers.tsx`) does this for the notice banner (API 43) on the five tab screens. Send it through the shared API client and keep the result only in the in-memory QueryClient (§3). Keep the component on its server markup (the skeleton) until hydration ends (`useSyncExternalStore` with a `false` server snapshot); otherwise data that arrives during hydration makes the first client render differ from the server HTML.
- **Query values in the URL**: reading `searchParams` in a server `page.tsx` makes the whole response request-time (`Cache-Control: no-store`). The server renders it on every request, the page cannot enter the bfcache, and every client navigation to it waits for a server round trip. Read the value in the browser with `useSearchParams` inside `<Suspense>` so the page stays static. The content under that boundary then leaves the static HTML and renders only after hydration, so start its data before hydration (previous item). The meal plan does this: `MealPlanFromQuery` reads `?mealPlanId=`, and `prefetchMealPlanOnFirstLoad` (`app/user/meal-plan/calendar/_lib/early-meal-plan.ts`) starts this month's calendar (API 39) and today's meals (API 40) together. Measure the first open too: without the early start, the static meal plan showed its content 0.2 s later (4/4, 2026-12-17).

### Standard pattern

Load code that opens after a tap:

```tsx
import dynamic from "next/dynamic";

import { reloadOnImportError } from "@/lib/lazy-import";

// The confirm modal and generation flow are used only after "레시피" is tapped
const loadQuickRecipeFlow = () =>
  import("../QuickRecipeFlow/QuickRecipeFlow").then((mod) => mod.QuickRecipeFlow);
const QuickRecipeFlow = dynamic(reloadOnImportError(loadQuickRecipeFlow), { ssr: false });

// Optional: start the download when the user is about to tap (hover, pointer down, focus).
// Ignore a failed preload; the tap loads it again through the wrapper.
const arm = () => {
  loadQuickRecipeFlow().catch(() => {});
};
```

Mount on first open and keep it mounted, so the close logic (`useDialogLayer`) runs as before (`CoachMarkHost`):

```tsx
const [hasOpened, setHasOpened] = useState(isOpen);
if (isOpen && !hasOpened) setHasOpened(true);
if (!hasOpened) return null;
return <CoachMark isOpen={isOpen} onClose={handleClose} />;
```

Draw the loading state in the container:

```tsx
if (query.isPending) {
  return (
    <div className={styles.list} aria-busy="true">
      <Skeleton width="100%" height="4.375rem" />
      <Skeleton width="100%" height="4.375rem" />
    </div>
  );
}
```

### Anti-patterns

- `"use client"` in `page.tsx` or a layout. It moves the whole tree into the client bundle.
- Reading `params` or `searchParams` in a server `page.tsx`. The whole response becomes request-time (`no-store`): the server renders every request, the page cannot enter the bfcache, and a tap from a list waits for a server round trip before the screen can start its query. Read them in the browser instead (blueprint §3 rule 6, e.g. `RecipeDetailFromRoute`). On 2026-12-18 (slow 4G, CPU 4×, 6 pairs each), this cut list → detail by 0.45–0.6 s on recipe, receipt, and shared recipe detail, and the first open of a detail page did not change. The content under that `Suspense` leaves the static HTML, so measure the first open of an entry screen too; it may need its data started before hydration.
- A top-level value that keeps a whole library in first load. In #537, an unused `z.object` schema kept all of zod (about 33 KB gzip) in the cart.
- `next/dynamic` for content that is visible on first paint. It adds a request before LCP and can shift the layout.
- Heavy markup in elements that are mounted but hidden. It is still in every server HTML. The closed quick menu's four outline icons (inline SVG) were about 40% of each tab screen's gzip HTML; they now render after the first hover, press, or focus on the button, with an empty box of the same size before that.
- Expensive work at mount for elements the user cannot see. In #537, the closed quick menu computed four liquid-glass maps on every tab screen.
- Replacing a visible text element after load (a changing `key`, or unmounting and mounting a new one). The browser records the new element as a new LCP candidate when it is larger, so an idle screen reports a late LCP. The notice banner did this every 10 s: Lighthouse with real throttling reported LCP about 20 s on the meal-plan calendar. Change the text of the same element and replay animations with `element.animate`.

### PR review checklist

- [ ] `page.tsx` and layouts have no `"use client"`.
- [ ] `page.tsx` does not read `params` or `searchParams` (except one-time keys such as the billing `authKey`).
- [ ] A new modal, sheet, or flow that is not visible on first paint is loaded with `next/dynamic` or `import()`.
- [ ] Every `next/dynamic` loader is wrapped in `reloadOnImportError`.
- [ ] Shared layouts (`app/layout.tsx`, `app/user/layout.tsx`, `app/_providers/`) gain no new top-level work or imports. They load on every screen. Exceptions: the first-load prefetches at module scope in `app/_providers/app-providers.tsx`, `prefetchNoticeSummaryOnFirstLoad` and `prefetchMealPlanOnFirstLoad` (one pathname check each, no new dependency; the meal plan one adds 0.4–0.5 KB gzip to every screen's first-load JS and lives in the meal plan route folder so that `app/_lib` stays page-agnostic, blueprint §3 rule 4). Page component modules are evaluated during hydration, so the same call in the tab header module started the request only 0.3–0.6 s before the banner appeared instead of 2.4–4.0 s (6 pairs, 2026-12-17).
- [ ] When a shared layout or a large dependency changes, first-load JS was checked with `pnpm next analyze`.

## 2. Perceived speed (optimistic updates and prefetching)

### When to use optimistic updates

Use an optimistic update only when all of these hold:

- One tap toggles a value, and the client knows the result before the server answers (save/unsave, favorite, heart, read). Deleting rows the user selected also counts, because the client knows which rows go (cart select-delete, meal slot delete).
- A failure is rare and can be undone without side effects the user already saw.
- The screen stays where it is.

Do not use one for:

- Results the server produces: AI generation, OCR, receipt registration.
- Changes whose counts the server decides: cart rows added or removed along with a recipe save or unsave, moving cart items to the fridge (the server decides which rows moved).
- Deletes that ask for confirmation or move to another screen.
- Payments.

Current optimistic mutations:

- `useSaveRecipeMutation`, `useUnsaveRecipeMutation`, `useToggleFavoriteMutation` (`app/_hooks/recipes.ts`)
- `useSharedRecipeSaveMutation` (`app/user/recipe/shared-recipes/[id]/_components/SharedRecipeDetailContainer/hook.ts`)
- `useMarkNotificationReadMutation` (`app/user/notification/notifications/_components/NotificationsScreen/hook.ts`)
- Select-delete in `useCartMutation` (`app/user/cart/cart-items/_components/CartContainer/hook.ts`). Moving to the fridge still changes the list after the response. On failure, the rows, the selection, and delete mode all go back to how they were before the tap.
- `useDeleteMealSlotMutation` (`app/user/meal-plan/calendar/_components/MealPlanContainer/hook.ts`). When it removes the last slot of a day, it also updates and restores that date in the calendar's days-with-meals.

### Standard pattern (TanStack Query)

Write optimistic updates in the mutation hook with `onMutate` / `onError` / `onSuccess`:

```ts
export function useToggleFavoriteMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (variables: ToggleFavoriteVariables) => {
      /* PUT or DELETE /api/v1/user/saved-recipes/{recipeId}/favorite */
    },
    onMutate: async (variables) => {
      // 1. Stop refetches already in flight so they do not overwrite the new value
      await queryClient.cancelQueries({ queryKey: recipeKeys.savedAll() });
      // 2. Change only the affected item
      patchSavedListFavorite(queryClient, variables.recipeId, variables.favorite);
    },
    onError: (_error, variables) => {
      // 3. Undo only that item. Restoring a whole-list snapshot would drop pages loaded meanwhile
      patchSavedListFavorite(queryClient, variables.recipeId, !variables.favorite);
    },
    onSuccess: (data, variables) => {
      // 4. Apply the server's answer, then refetch
      patchSavedListFavorite(queryClient, variables.recipeId, data.favorite);
      void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
    },
  });
}
```

- If the previous value cannot be derived from the variables, return it from `onMutate` and restore it in `onError`. For example, `patchRecipeSaveState` returns the previous `saved` and `favorite`.
- The button stays disabled while the request runs (blueprint §5, double submits, #444). Only the displayed value changes early.
- The screen shows the failure the usual way, in its own `onError`: a toast with `getErrorMessage` and `trackErrorShown`.
- When the error means the value is already in the target state, do not undo it. For example, `SAVED_RECIPE_NOT_FOUND` on unsave means the recipe is already unsaved.

### When to prefetch

- Leave `<Link>` prefetch at its default. With `partialPrefetching: true`, Next prefetches the target route's app shell when the link enters the viewport. Tab and header links depend on it for fast navigation.
- Use `prefetch={false}` for rarely used links to routes outside the normal flow. In the App Router this turns off both viewport and hover prefetch, so the route loads after the tap.
- Measure before you change prefetch. In #537, delaying the prefetch of the quick menu's hidden links made some screens faster and others slower, so the change was reverted.
- Call `queryClient.prefetchQuery` only when the next screen is very likely. In #537, starting a query earlier did not improve simulated LCP. With real throttling, starting the notice summary before hydration did (§1, "Data behind the first large text"): this rule is about the next screen, not the current one.

### Anti-patterns

- Server Actions, or `useOptimistic` with a form `action`, for backend changes. Business logic belongs to Spring (blueprint §1).
- Restoring a whole infinite-list snapshot in `onError`.
- An optimistic update without `cancelQueries`. A refetch that started earlier overwrites the new value.
- An optimistic update for a result the server decides (cart rows added by a recipe save, rows moved to the fridge) or for an action that moves to another screen.
- Letting the user tap again while the request runs. It sends conflicting requests.
- `prefetch={true}` on every link, or calling `router.prefetch` in a loop.

### PR review checklist

- [ ] Optimistic updates are used only for the toggle cases above.
- [ ] `onMutate` cancels the affected queries before changing them.
- [ ] `onError` undoes only the changed item, and the screen shows the error.
- [ ] `onSuccess` applies the server value and invalidates the affected keys.
- [ ] The button is disabled while the request runs.
- [ ] Any prefetch change comes with before/after measurements.

## 3. Data caching and revalidation

Next's fetch cache (`force-cache`, `revalidate`, `revalidateTag`, `no-store`) does not apply here:

- Server data is fetched in the browser through TanStack Query.
- With `cacheComponents`, route segment configs are ignored (blueprint §7).
- The service worker never stores `/api/` responses (`app/sw.ts`, `NetworkOnly`).

Cache with `staleTime` tiers instead. They are the `STALE_TIME` constants in `app/_api/cache-policy.ts`. Combine them with invalidation.

### When to use (four tiers)

| Tier | Data | Setting | Examples |
| --- | --- | --- | --- |
| 1. Static | Rarely changes, same for everyone | `STALE_TIME.static` (10 min). Invalidate where it changes | Ingredient unit dictionary |
| 2. Periodic | Shared data that changes on a schedule | `STALE_TIME.periodic` (5 min) | Weekly top recipes |
| 3. Realtime | Personal data that must be fresh on every open, or an order the server freezes | `STALE_TIME.realtime` (0), often with `gcTime: 0`; ranking uses the default 5-minute `gcTime` (#742) | Notification list, discarded items, shared recipe detail, ranking (#742 exception) |
| 3. Realtime (short) | Changes often, but two parts of one screen read it | `STALE_TIME.short` (30 s) | Meal-plan calendar |
| 4. Default | Other personal data, search and filter lists | `STALE_TIME.default` (60 s, the QueryClient default). Put every condition in the queryKey | Fridge, cart, saved recipes, receipts |

Rules:

- Every mutation invalidates the queries it affects, across domains too (cart, notification summary). This replaces `revalidateTag`.
- Put every request condition (filter, sort, search, month) in the queryKey. Do not read a condition only inside `queryFn`.
- Use `gcTime: 0` in two cases:
  - Lists that must restart from page 0 when reopened (notifications).
  - Details that must not show an earlier success (shared recipe detail).
- Ranking exception (#742): keep inactive pages for the QueryClient default 5-minute garbage-collection window so a detail round trip or re-entry from recipe home reuses loaded rows (user decision 2026-12-09). A detail round trip also supports Next scroll restoration; re-entry from home does not guarantee the same scroll position. Start from the first page after cache collection or a full reload. Keep `staleTime: 0`, normal revalidation, and removal of known inaccessible posts. Search/sort conditions stay in separate query keys.
- Keep personal data only in the in-memory QueryClient. No `localStorage` or IndexedDB persistence, and no service-worker caching.
- Moving a query to another tier is a policy change. Write the reason in the commit body and in the query's comment.

### Standard pattern

```ts
import { STALE_TIME } from "./cache-policy";

export function useWeeklyTopQuery() {
  const week = useKstWeek();
  return useQuery({
    // Put the KST week in the key so a new week never reuses last week's cache (#730)
    queryKey: sharedRecipeKeys.weeklyTop(week),
    enabled: week !== null,
    queryFn: async ({ signal }) =>
      unwrap(await api.GET("/api/v1/user/shared-recipes/weekly-top", { signal })),
    staleTime: STALE_TIME.periodic,
  });
}
```

### Anti-patterns

- Number literals for `staleTime` (`staleTime: 300000`).
- Caching backend data with `fetch(url, { cache: "force-cache" })`, `next: { revalidate }`, or `revalidateTag`, in client code or a Route Handler.
- `staleTime: Infinity` for personal data.
- Copying server data into Zustand or component state as a cache.
- `resetQueries` on unmount. It refetches while observers are still attached (blueprint §5, paged lists).

### PR review checklist

- [ ] `staleTime` uses `STALE_TIME`, and the tier matches the table.
- [ ] Each mutation invalidates every affected key, including other domains.
- [ ] The queryKey includes every request condition.
- [ ] No Next fetch-cache options are used for backend data.

## 4. Event and network optimization (debounce and throttle)

### When to use

- **Debounce**: typed text that becomes part of a request (search keyword, `?q=`) goes through `useDebounce` (`app/_hooks/useDebounce.ts`, 300 ms) before it enters the queryKey. An emptied field may skip the wait.
- **Throttle**: do not throttle scroll or resize events by time. Use the browser observers:
  - End of a list: `IntersectionObserver` (`app/_hooks/useInfiniteScroll.ts`, `app/_components/LoadMore`).
  - Size changes: `ResizeObserver`, with the work done once per frame through `requestAnimationFrame` (`app/_components/LiquidGlass/useLiquidGlass.tsx`).
  - Repeated taps: disable the button while the request runs (#444). This is not a throttle case.
- Add `app/_hooks/useThrottle.ts` only when a real case appears that the observers cannot cover, such as sending a value on every pointer move. Build it with the `requestAnimationFrame` pattern below.

### Standard pattern

Debounce a search:

```tsx
const [keyword, setKeyword] = useState("");
const debouncedKeyword = useDebounce(keyword);
const query = useQuery({
  queryKey: searchKeys.list(debouncedKeyword.trim()),
  queryFn: /* ... */,
});

return <input value={keyword} onChange={(event) => setKeyword(event.target.value)} />;
```

Do size-dependent work at most once per frame:

```ts
useEffect(() => {
  if (!element) return;
  let frame = 0;
  const observer = new ResizeObserver(() => {
    if (frame) return;
    frame = requestAnimationFrame(() => {
      frame = 0;
      measure(element);
    });
  });
  observer.observe(element);
  return () => {
    observer.disconnect();
    cancelAnimationFrame(frame);
  };
}, [element]);
```

### Anti-patterns

- A request on every keystroke.
- Debouncing the input's displayed value instead of the value that enters the queryKey. The field then lags behind typing.
- `window.addEventListener("scroll", ...)` to detect the end of a list.
- A `setTimeout` throttle around layout reads.
- Adding lodash or another library for debounce or throttle.

### PR review checklist

- [ ] Typed text reaches the queryKey only through `useDebounce`.
- [ ] List ends use `LoadMore` / `useInfiniteScroll`, not a scroll listener.
- [ ] Size- or scroll-dependent work runs at most once per frame.

## 5. Large lists (virtualization and memoization)

### When to use

- **Server paging**: paged APIs use `useInfiniteQuery` and `LoadMore` (20 per page, ranking 10; blueprint §5).
- **Chunked rendering**: a list the server returns whole but that can reach about 100 rows or more is drawn 50 rows at a time with `LoadMore`. Example: discarded items (#561).
- **Virtualization**: `@tanstack/react-virtual` is not installed. Consider it only when one screen must keep more than about 300 rows mounted and chunked rendering is not acceptable. Adding the library needs team approval (`frontend/AGENTS.md`). Known candidate: the fridge list draws every ingredient at once (test accounts have 300).
- **Memoization**: this project does not enable the React Compiler (check `next.config.ts` before relying on it).
  - Derive list data in the query's `select`, or in `useMemo` keyed on `query.data`, when the derivation loops over the list (for example `toSavedRecipeList`).
  - Use `useCallback` or `memo` only when a measured re-render cost exists or a memoized child needs a stable prop.

### Standard pattern

Chunked rendering of a list the server returns whole (`DiscardedContainer`):

```tsx
const PAGE_SIZE = 50;
const [shown, setShown] = useState({ month: "", count: PAGE_SIZE });
// Start from the first 50 again when the month changes
const visibleCount = data && shown.month === data.month ? shown.count : PAGE_SIZE;
const visibleItems = data ? data.items.slice(0, visibleCount) : [];

return (
  <>
    <ul className={styles.list}>
      {visibleItems.map((item) => (
        <DiscardedRow key={item.id} item={item} />
      ))}
    </ul>
    <LoadMore query={chunkQuery} />
  </>
);
```

Per-row pending state is a `Set` of ids, so the list itself is not re-created:

```tsx
const [pendingIds, setPendingIds] = useState<ReadonlySet<number>>(() => new Set());
<FavoriteButton disabled={pendingIds.has(row.recipeId)} />
```

### Anti-patterns

- Index as `key`, or a key that changes on every render.
- Mounting thousands of rows with images at once.
- Wrapping every handler in `useCallback` and every component in `memo` without a measured need.
- Re-creating the whole list in state on every toggle.
- Adding a virtualization or list library without approval.

### PR review checklist

- [ ] Each list either pages from the server or draws at most about 100 rows at once.
- [ ] Row keys are server ids.
- [ ] Derivations over the list are in `select` or `useMemo`.
- [ ] Any new memoization has a reason in a comment or the PR.

## 6. Media and bundle

### When to use

Images:

- Use `next/image` for every image. The exception is blob or object URLs of photos the user just picked; those use `<img>`.
- Always set `sizes`, and set `width`/`height` or put the image in a fixed aspect-ratio box so it does not shift the layout.
- Use `priority` only on the image that is the first-screen LCP candidate. Current uses: splash and login logos, the receipts hero, the first two fridge hero images, the shared recipe photo, and the About us hero (Open Graph image).
- `placeholder="blur"` works only for statically imported local images, where Next generates `blurDataURL`. User photos from the API have no blur data, so show a `Skeleton` background in a fixed box instead.
- Downscale user photos before upload (blueprint §12).

Fonts:

- Body text uses Pretendard, loaded as unicode-range subset CSS. Only the subsets that almost every screen uses are preloaded through `next/font` (`app/fonts/pretendard-preload.ts`, generated by `pnpm gen:fonts`). Change the preload set only with a measured gain.
- The `@font-face` CSS for the other subsets (`public/fonts/pretendard/pretendard.<hash>.css`, about 40 KB gzip) must not block the first paint. `app/layout.tsx` preloads it and attaches it with an inline script instead of importing it (blueprint §6). Do not import it or other large CSS that the first paint does not need in `app/layout.tsx`: every imported CSS file is a render-blocking `<link>` on every route.
- The logo uses Gmarket Sans through `next/font/local`, with subset files and `preload: false`.

Third-party scripts:

- There are none today. Analytics go through the in-house tracker (blueprint §11).
- If one becomes necessary, ask first: it adds an outside service and may send personal data. Load it with `next/script`, `strategy="lazyOnload"` (or `afterInteractive` when it must run before the first interaction).

Libraries on every screen:

- A library whose work cannot be seen until the user scrolls or acts loads with `import()` after hydration, not in the shared first-load JS. Keep a CSS fallback so the UI works before it arrives and when the request fails (offline, or a 404 right after a deploy). Example: OverlayScrollbars (`loadOverlayScrollbars` in `app/_lib/overlay-scrollbar.ts`, gzip about 13 KB, removed from the first-load JS of every screen on 2026-12-17). Until it attaches, `OverlayScroll` boxes scroll natively with the native bar hidden (`:not([data-overlayscrollbars-viewport])` in `overlayScroll.module.css`), and the page keeps the browser scrollbar.

### Standard pattern

```tsx
import Image from "next/image";

<div className={styles.photo}> {/* fixed aspect-ratio box in CSS Modules */}
  <Image src={photoUrl} alt="" fill sizes="(max-width: 480px) 100vw, 480px" />
</div>;
```

```tsx
import Script from "next/script";

<Script src="https://example.com/widget.js" strategy="lazyOnload" />;
```

### Anti-patterns

- A plain `<img>` for a server image.
- `next/image` without `sizes`.
- `priority` on several images, or on an image below the fold.
- Google Fonts `<link>` or `@import`, or a font file for every weight with the full Korean set.
- A third-party `<script>` in `app/layout.tsx`, or `strategy="beforeInteractive"`.
- A new dependency for something a few lines can do.
- Letting the service worker precache files that screens never request by that URL. Raster images in `public/images/` and `public/logo/` are excluded because screens load them through `next/image`, and so are chunks used only by `app/dev/` or `app/admin/` (blueprint §7).

### PR review checklist

- [ ] New images use `next/image` with `sizes` and a fixed size or aspect-ratio box.
- [ ] `priority` is only on the first-screen LCP image.
- [ ] No new font files or external font links.
- [ ] No new third-party scripts without approval.
- [ ] First-load JS checked with `pnpm next analyze` when a dependency is added.

## 7. Measuring

- Use Lighthouse 12.8.2 mobile (simulate) on a production build (`pnpm build && pnpm start`). Run three times and take the middle value.
- Simulated CPU is the host CPU slowed down 4×. Scores and TBT move with the host's state (power, heat, background work). The report's `benchmarkIndex` shows it.
  - Compare the before and after builds alternately in the same session.
  - Record `benchmarkIndex` with the results.
  - Do not compare runs from different times of day.
- On the tab screens, the LCP element is the header notice that appears after the API answers. Simulated LCP is therefore close to all main-thread work before it, and starting requests earlier rarely shows there. With real throttling the request start matters too: the summary request waited for hydration, and starting it before hydration cut cart LCP by 168 ms (6 pairs). Measure LCP changes with real throttling, not only simulation.
- Keep a change only if it improves the measurement, and write the numbers in the commit body. Revert it otherwise.
