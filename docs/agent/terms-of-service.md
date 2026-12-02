# Terms of Service

> English translation of [`../developer/terms-of-service.md`](../developer/terms-of-service.md). The Korean document is the original and the text users see (`/public/legal/terms-of-service`, linked from the login screen). When either changes, update both and `frontend/lib/legal/terms-of-service.ts`. Do not change the policy values here without the Korean original.

## Article 1. Purpose

These terms set the conditions and procedures for using Remake (the "Service") provided by Junho Lee (the "Operator"), and the rights and duties of the Operator and users.

## Article 2. Service

The Service provides:

1. Fridge ingredient management (manual add, expiry check, used/discarded records)
2. Ingredient registration by receipt photo; monthly food spending and spending patterns
3. AI recipe generation from fridge ingredients and recipe saving
4. AI weekly meal-plan generation and meal edits
5. Cart (missing ingredients added automatically)
6. Expiry notifications (in-app only)
7. Recipe sharing space and weekly popular recipes
8. Premium subscription (paid; separate payment terms apply)

## Article 3. Sign-up and accounts

1. Logging in with a Kakao, Naver, or Google account means the user agrees to these terms and has checked the privacy policy, and creates an account. The terms and the privacy policy can be read on the login screen.
2. Logins with different social accounts are different accounts. Accounts are not merged.
3. Users can delete their account at any time in Settings > Delete account. Deletion removes fridge ingredients, receipts, meal plans, cart, notifications, and the like. Recipes posted to the sharing space and not deleted stay as anonymous posts. An active premium subscription ends immediately.

## Article 4. Usage limits

Generation limits by plan are below. Receipt scans have no limit.

| Item | Basic | Premium |
| --- | --- | --- |
| AI recipe generation | 2 per day | 4 per day |
| AI meal-plan generation | 1 per month, 5 days each | 4 per month, 7 days each |

- Daily limits reset at 00:00 every day; monthly limits reset at 00:00 on the 1st of each month (Korea time).
- Failed generations are not counted.
- Authors of shared recipes ranked 1st–3rd in the weekly popular recipes get extra recipe generations (1st 10, 2nd 6, 3rd 3), to be used within one month of the grant date.
- With too few ingredients, a meal plan is made only for the days possible.

## Article 5. AI-generated information

1. Recipes and meal plans are made by AI from the ingredients, number of people, and excluded ingredients the user entered. The Operator does not guarantee their accuracy, nutrition, or allergy safety. Before cooking, users must check ingredient contents, allergens, cooking method, and doneness themselves. Meal plans do not replace medical or nutrition advice.
2. Receipt recognition results and expiry dates are for reference; users can check and edit them before registering.

## Article 6. Sharing space

1. Only recipes made in the Service can be posted, with one cooking photo and a title.
2. Posts do not show author information.
3. The following may not be posted: offensive images, advertising titles, dangerous recipes, photos or text that infringe others' rights.
4. Users can report a post with the flag button (once per post); the Operator reviews it and may hide the post.
5. Rights to posted photos and text stay with the author, who agrees to their display within the Service. Authors can delete their posts at any time. Posts not deleted before account deletion stay as anonymous posts.
6. If the Operator confirms a report as a rule violation, use is restricted by the number of violations:

| Violation | Restriction |
| --- | --- |
| 1st | Recipe sharing suspended for 7 days |
| 2nd | Recipe sharing suspended for 30 days |
| 3rd | Account suspended for 30 days |
| 4th | Account suspended (permanent) |

## Article 7. User obligations

Users must not use another person's account, call the Service abnormally (automation, etc.), or disrupt its operation.

## Article 8. Service changes and interruptions

The Operator may change the Service or pause it for maintenance or failures, with notice in the Service in advance.

## Article 9. Limitation of liability

The Operator is not liable for damage caused by natural disasters, user fault, or failures of external services (social login, payment, AI, OCR), unless caused by intent or gross negligence.

## Article 10. Changes to the terms

Changes are announced in the Service 7 days before they take effect (30 days for changes unfavorable to users).

## Article 11. Disputes

These terms follow the laws of the Republic of Korea. Contact: sjsk3358@gmail.com

- Effective date: December 1, 2026

## Approved revision — hidden shared posts (#463, 2026-12-01)

This is an approved revision awaiting activation, not the currently effective public terms. Preserve the current text above and the current public frontend export. After #464/#465 implementation, the existing Article 10 notice process and an effective date are confirmed, activate this wording and frontend/lib/legal/terms-of-service.ts TERMS_OF_SERVICE_REVISION. Do not backdate activation to the decision date.

### Replacement for Article 3, paragraph 3

Users may withdraw in Settings > Delete account. Fridge ingredients, receipts, meal plans, cart, notifications and similar data are deleted; undeleted VISIBLE shared posts stay anonymous. Operator-hidden posts remain nonpublic with their original 30-day cleanup deadline. Active premium subscriptions end immediately.

### Replace Article 6, paragraphs 1–6 with paragraphs 1–7 below

1. Only Service-generated recipes may be shared, with one cooking photo and a title.
2. Author information is not shown.
3. Offensive images, advertising titles, dangerous recipes and content infringing others' rights are prohibited.
4. Users may report once per post. The Operator may hide a post after confirming a violation. Report submission alone does not restrict author editing/deletion.
5. Rights remain with the author, who agrees to display within the Service. Authors may delete their VISIBLE posts; after operator hiding they cannot edit or delete the hidden post.
6. Retain the hidden shared title/photo privately for 30 days from the first operator hide time, then remove them through system cleanup. Retain the existing minimum report-result/sanction/weekly-sharing/ranking/reward and relational history. Withdrawal neither republishes the post nor extends the deadline.
7. Operator-confirmed violations incur the unchanged sanction table above. After a finite sanction ends, eligible new sharing is allowed again unless another restriction applies, but the offending post is not automatically republished. Permanent account suspension has no automatic end.

The existing sanction levels and durations are unchanged.

- Revision effective date: pending notice and effective-date scheduling.

Implementation status checked on 2026-12-02 (#466): backend #464 / PR #476, title/photo PATCH #455 / PR #459, and hidden FE #465 / PR #477 are merged into dev. Public mutation integration remains #299. Merge completion does not prove production activation or notice completion. #473 owns notice/effective dates, public-export switching and explicit policy activation; no effective date is assigned here.
