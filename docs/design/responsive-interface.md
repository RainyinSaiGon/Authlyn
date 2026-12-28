# Authlyn interface review

The review covered the public web app, account settings and admin console. The main priorities were letting people sign in without dead ends, making consent understandable and keeping admin actions reachable on small screens.

## Findings and decisions

| Observed in the original build | Change | What to verify |
| --- | --- | --- |
| The homepage named customers and an SDK that the repository did not substantiate. | The homepage links to implemented features. The quickstart points to the local OpenID Connect setup. Hosted pricing is marked as illustrative. | Follow the quickstart and inspect the destinations of each feature link. |
| The sign-in form offered a passkey button with no action. The account navigation included a missing Notifications page. | Remove the dead routes from navigation and mark unimplemented sign-in options as previews. Keep password autofill, paste and a keyboard-accessible reveal control. | Tab through sign-in and submit with Enter. Check the return path after signing in from a protected page. |
| Users could see the application name on the permission page but had little context for verifying the client. | Show the client ID, signed-in account, requested permissions, prior grants and where to revoke access. | Confirm that Cancel posts no scopes and Allow posts the requested scopes. |
| At 320 CSS pixels the fixed admin navigation left 80 pixels for the main pane. Long tables obscured fields. | Switch to expandable navigation and labeled rows on narrow screens. Constrain dialogs to the available height. | Open a menu, press Escape and check focus. Inspect the last column of a session and reach the actions in a short dialog. |
| A newly created API key appeared in full immediately. | Mask the key until explicitly revealed. Allow copying while masked and explain manual copying if the clipboard is blocked. | Test both clipboard outcomes. Dismiss the notice and check that the full key disappears. |
| Reading a specific day on the sign-in chart required more than a visual overview. | A range control exposes individual day counts to keyboard and touch users. A table provides the full series to screen readers. | Focus the chart, move with arrow keys and change the date range. |

## Browser observations

Using the production build at commit `c9119a0` as the baseline, a Chromium sweep covered 26 page and dialog states at 320, 390, 768, 1024 and 1440 CSS pixels. It flagged a layout if the document or a checked content container had a scroll width more than two pixels greater than its client width. The baseline flagged 42 of 130 combinations. The updated build flagged zero. The sweep included the home, docs and pricing pages, four authentication states, six account states and thirteen admin views. Individual table rows and dialogs also received visual review.

The initial minified JavaScript for public pages fell from 616,142 bytes to 492,300 bytes including the shared input module. Account, admin and preview screens load separately. These figures measure uncompressed build size. Network time depends on compression and caching.

Run `npm ci`, `npm run lint`, `npm run build`, `npm test` and `npm run test:e2e` from `frontend/` with Playwright Chromium installed. The [small-screen tests](../../frontend/e2e/responsive.spec.ts) exercise navigation, keyboard focus, a key dialog and chart inspection. The wider layout sweep was a separate review using the in-memory API and sample records.

The tests do not exercise a deployed Spring server, external login providers or physical devices. Automated accessibility checks have limited coverage of gradients, screen readers and actual user comprehension. The findings are from inspection and browser testing. No usability study was conducted.

## Design references

- [WCAG 2.2 reflow](https://www.w3.org/WAI/WCAG22/Understanding/reflow.html) informed the 320 CSS pixel check.
- [WCAG 2.2 target size](https://www.w3.org/WAI/WCAG22/Understanding/target-size-minimum.html) informed control sizing and spacing.
- [Accessible authentication](https://www.w3.org/WAI/WCAG22/Understanding/accessible-authentication-minimum.html) and [sign-in form best practices](https://web.dev/articles/sign-in-form-best-practices) informed password entry and autofill.
- [OpenID Connect Core, section 3.1.2.4](https://openid.net/specs/openid-connect-core-1_0.html#Consent) informed the permission review. The authorization server and submitted form fields are unchanged.
