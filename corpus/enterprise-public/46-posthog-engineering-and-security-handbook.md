# [PostHog] 研发交付流程、代码评审与安全规范手册 (Engineering & Security)

- **所属企业 / Company**: PostHog Inc.
- **文档类别 / Category**: 研发规范与代码评审 (ENGINEERING)
- **访问权限 / Access Level**: ALL_EMPLOYEES
- **官方原文来源 / Official Source**: https://github.com/PostHog/posthog.com/blob/master/contents/handbook/engineering/development-process.md
- **公开协议 / License**: MIT License (PostHog Public Company Handbook)
- **中文导览摘要**: 摘录自 PostHog 官方开源工程与安全手册，涵盖产品工程开发流程、代码审查准则及企业信息安全与账号防护日常规范。

---

## How We Review Code

Almost all PRs made to PostHog repositories need a review before merging. We do this because, almost every time we review a PR, we find a bug, a performance issue, unnecessary code, or UX that could have been confusing. Here's how we do it:

## Review requirements

PRs can be written by humans or by agents (like the PostHog Slack app). See Creating PRs for how we distinguish AI-assisted human-authored PRs from fully automatically generated agent-authored PRs. Either way, the normal rule is that every PR needs a review before merging, and a human always merges. If you need an urgent review, ask in the `#dev-stamp-exchange` Slack channel. For true emergencies where no one else is available, an admin can bypass review requirements.

Who should review depends on who wrote the code:

- **Human-authored PRs** can be reviewed by a team member or by Stamphog, our AI approval agent (see Enabling Stamphog on a repo). Stamphog runs deterministic checks first (size, file ownership, tier) and then does an LLM review for approval eligibility and suggestions. Stamphog is the only AI approval agent whose approval can satisfy the review requirement, and only for eligible human-authored PRs, so a team member can merge.
- **Agent-authored PRs** always require a human review since we want at least one human in the loop. A team member must review the PR and approve it before merging.

We encourage the use of AI review agents (Codex, Copilot, Greptile, etc.) on PRs. Run them when they're useful, whether before opening a PR, while iterating, or before requesting a human review, and respond to or resolve meaningful comments. Other AI review agent comments and suggestions do not count as approval, but they catch things humans miss and speed up the review process. Avoid adding more agent reviews when the PR already has automated feedback. Three agents arguing with each other is noisy, unless the extra agent has a niche focus like security.

### Enabling Stamphog on a repo

Stamphog is off for a repo until someone turns it on. Repos opt in one at a time, in two steps:

1. Add the repo to the Stamphog GitHub App installation on the [PostHog org's installed apps page](https://github.com/organizations/PostHog/settings/installations/113819412). The install flow syncs the repo into Stamphog. You need org owner rights, or an org owner has to approve the request.
2. Turn reviews on for the repo in the Stamphog scene, and pick the review mode. Ask for a review through the PostHog MCP tool `code-review-approvals-runs-create` with `repository` and `pr_number`, or comment exactly `@posthog stamp` on the PR with nothing else in the comment. The comment asks for one review of the current head, so comment again after a push. In label mode only PRs that ask are reviewed, which is what every repo uses today. In auto mode every PR is reviewed. The daily Slack digest of Stamphog-approved merges is a separate toggle, and it needs reviews on.

Repo-level policy is optional. Stamphog reads `.stamphog/policy.yml` and `.stamphog/review-guidance.md` from the repo's default branch and layers them over hosted defaults, so a repo with no `.stamphog/` directory gets the defaults. Stamphog can never approve a change to those files. It reads them from the default branch and never from the PR head, and every edit to them routes to a human reviewer.

Developer Experience owns Stamphog and PostHog Review. Questions go to #team-devex, including a Stamphog decline that looks wrong.

## What reviews are for

Automated reviewers are useful for cheap, repetitive checks: obvious bugs, missing tests, typo-level mistakes, suspicious edge cases, and things that look like lint or static analysis. They reduce noise for humans, but they don't replace human judgment.

Human reviewers should focus on things agents are bad at:

- Does this solve the right problem for customers?
- Is this the right thing to build at all?
- Does it fit the team's direction and the surrounding product context?
- Is the UX clear?
- Is the approach simple, maintainable, secure, and scalable?

Reviews also build shared context and collective ownership. They are a chance to teach, learn, and make sure more than one person understands important changes. The author still owns correctness: reviewers help reduce risk, but approval does not move responsibility away from the person responsible for the PR.

If a change has long-term impact, such as architecture, schema, API, dependency, framework, or build changes, ask or pair with someone who has deeper context before merging. The goal is not to gatekeep, but to understand the tradeoffs and avoid surprising the team later.

If a change affects public behavior, docs, examples, changelogs, APIs, configuration, or defaults, review those as part of the PR too. Changes that need human judgment should get human review rather than relying on agents alone. This is especially important for SDK changes. Our SDK guidelines call out that public APIs, configuration, defaults, and behavior that affects customers need human review for ergonomics, platform fit, and long-term support cost.

Don't spend human review cycles on syntax formatting or preferences that a formatter, linter, or agent should catch.

> The one sanctioned exception is the break-glass Force-merge a PR Slack app, used in exceptional cases (almost always during an incident) to merge a PR without the normal review and checks. Every use is audited.

## Before requesting a review

The best way to get a fast, useful review is to make your PR easy to review.

  - **Keep PRs small.** If your change touches many files or mixes unrelated concerns, break it into a stack of smaller PRs. Smaller PRs get reviewed faster and reviewed better.
  - **Open a draft PR.** This keeps notifications quiet and lets you iterate without pinging reviewers.
  - **Use AI reviewers** (e.g. Copilot) or your own agent review where useful, and resolve meaningful comments. Iterate until they're only leaving nit-level feedback.
  - **Self-review your own diff.** Read through it as if you're seeing it for the first time. You'll catch obvious issues before someone else has to.
  - **Write a clear description.** Explain what the change does and why. Link the issue. Explain important tradeoffs or approaches you considered but rejected. If there's context a reviewer needs, put it in the description so they don't have to guess.
  - **Annotate specific lines when useful.** Leave comments on non-obvious code, risky tradeoffs, or places where extra context will help the reviewer.
  - **Ask the right person or team.** Pick reviewers who have the context needed for the change, but avoid assigning a crowd. If multiple teams need to weigh in, be clear who should review which part.
  - **Add screenshots or GIFs for UI changes.** A reviewer shouldn't have to pull the branch and navigate to the right page just to see what a button looks like.
  - **Describe validation.** Say what you tested, what manual QA you did, and why tests weren't added if applicable.
  - **Avoid unnecessary rebases once review has started.** They can orphan review comments and make it harder for reviewers to see what changed.
  - **Make sure CI is green.** Don't ask someone to spend time reviewing code that doesn't pass checks.
  - **Mark it ready for review.**

After you make changes, re-request review and leave a short comment when important feedback has been addressed, especially if the fix is not obvious from the diff.

If your repository needs a clearer signal that a PR is ready for review, consider adding a lightweight checklist to your PR template. For example: "I've self-reviewed this PR", "I've run or added AI review and addressed relevant comments", and "This PR was agent-authored and needs human review." Keep this repository-specific and only add it if it reduces confusion.

## Have a flick through the code changes

#### What to look for:
  - Does the code fit into our coding conventions?
  - Is the code free of bugs?
  - How will the solution perform at huge scale?
    - Are the database queries scalable (do they use the right indexes)?
    - Are the migrations safe?
  - Are there tests and do they test the right things?
    - Do they cover the requirement or defect, not just implementation details?
    - Do they simulate how a user would call the API or use the UI where possible?
    - Do they cover permissions and access control where relevant?
    - If tests were AI-written, do the assertions prove the behavior is correct rather than only passing?
    - Are the tests simple enough to trust, without unnecessary branching or looping?
  - Is the solution secure?
    - Is there no leakage of data between projects/organizations?
  - Is the code properly instrumented for product analytics?
  - Is there logging for changes potentially affecting infrastructure?
  - Are analytics query changes covered by snapshot tests? Does the SQL generated make sense?

#### What _not_ to look for:
  - Syntax formatting. If we're arguing about syntax, that means we should be using a formatter or linter rule.

## Run the code yourself

#### What to look for:
  - Does the PR actually solve an issue?
    - Are we building the right thing? (We should be willing to throw away PRs or start over)
    - Is there anything here we should not build?
  - Does the change offer a good user experience?
  - Does the UI of the change fit into our design system?
  - Should the code be behind a feature flag?
    - If the code is behind a feature flag, do all cases work properly? (in particular, make sure the old functionality does not break)
  - Are all possible paths and inputs covered? (Try to break things!)

#### What _not_ to look for:
  - Issues unrelated to this PR. Create new, separate issues for those.

The emphasis should be on getting something out quickly. Endless review cycles sap energy and enthusiasm.

## Turnaround

Aim to respond to review requests within one working day. You don't have to finish the review. Even a quick "I'll look at this properly tomorrow" or "this needs someone from [@team-name] to review" unblocks the author and sets expectations. Leaving a PR in limbo for days is worse than a fast "I can't review this."

## Requesting a review outside your team

Not every team has someone available to review your PR right away. Posting in #dev-stamp-exchange is a way to ask for a quick-turnaround review from someone outside your team. This is fine, but quick turnaround doesn't mean lower standards.

#### When this is appropriate:
  - The PR is small and self-contained (think single-digit files changed)
  - It doesn't require deep product or architectural context to understand
  - CI is green and any automated review comments are addressed

#### What's still expected from the reviewer:
  - Actually read the diff. Don't just hit approve
  - Consider using AI-assisted review tools (e.g. add Copilot as a reviewer) to catch things you might miss
  - If your approval is intentionally low-context to unblock someone, say that in the review so the author knows to seek deeper help if needed
  - Flag anything that looks off, even if you're not deeply familiar with the area

#### When to push back instead of approving:
  - The PR is too large or complex to review without context
  - There are no tests, no description, or no visual evidence of the change working
  - You're not confident the change is safe. Say so. "I can't meaningfully review this. You need someone with more context" is always valid feedback

## Partial reviews

If you were asked to review only one aspect of a PR (e.g. copy, design, infra, security), submit your review as **Comment**, not **Approve**. An Approve from any reviewer clears the review requirement and marks the PR mergeable, so it should mean "I reviewed this against the full checklist above." Reserve Approve for when you actually did.

If multiple reviewers are splitting aspects of a PR, the author is responsible for making sure at least one Approve came from someone who reviewed the code. CODEOWNERS can enforce this on a per-path basis where it matters.

## Choosing a GitHub review state

Use **Comment** for thoughts, questions, suggestions, partial reviews, or feedback where the author can use their judgment.

Use **Approve** when you think the PR is safe to merge. It's fine to approve with nits or suggestions.

Use **Request changes** only when you believe merging the PR as-is would be seriously unsafe and you can keep the feedback loop moving. Examples include security or privacy risks, data loss or corruption, migrations that are unsafe or hard to roll back, unexpected breaking changes to public APIs or contracts, or changes likely to materially harm customers or the company.

Remember that **Request changes** blocks the PR until you approve a later revision or the state is dismissed. A `blocking:` comment can be submitted with **Comment**, especially when something must be fixed but you cannot own prompt follow-up. Authors and mergers should not merge while unresolved `blocking:` comments remain, even if those comments were submitted with **Comment**. If you use **Request changes**, make the required change explicit, watch for the author's response, and re-review promptly. If you won't be available, prefer **Comment** or hand off to someone who can follow through.

---

## Company Security Practices

It is critical that everyone in the PostHog team follows these guidelines. We take people not following these rules very seriously - it can put the entire company and all of our users at risk if you do not.

## Overview

We maintain a robust security program that follows best practice in order to meet the needs of our PostHog Cloud customers, making PostHog the ideal solution for customers who have GDPR, SOC 2, or CCPA obligations themselves. PostHog Cloud customers own the data they send to us for processing. We collect and analyze data about the use of PostHog Cloud by our customers, but that data does not include the user data that customers send to us to process on their behalf.

This page covers SOC 2, GDPR, and CCPA compliance.

For information about security advisories and CVEs, see our advisories & CVEs page.

## Multi-factor authentication

All team members are required to enable multi-factor authentication (MFA) on their accounts. **Passkeys are the preferred method** for securing all accounts — they are phishing-resistant, easy to use, and supported by most major services including Google Workspace, GitHub, 1Password, and macOS.

Please set up passkeys for Google Workspace and GitHub at the very least. If you are new, please do this within your first week so you don't get locked out.

It is recommended to have most passkeys saved in 1Password itself, which will allow you to use them from your phone.

### Yubikeys

We previously required all employees to purchase and configure two Yubikeys. These have been replaced with passkeys, and Yubikeys are no longer required nor recommended.

## Signed commits

Every commit pushed to a PostHog repository must be cryptographically signed. An org-wide GitHub ruleset enforces this on all branches, so we can verify who authored a commit instead of trusting the `Author` field, which anyone can set. Engineers should set up commit signing in their first week.

## Mobile device management (MDM)

We use [Fleet](https://fleetdm.com/) to manage all of our laptops. It applies targeted policies that raise the security baseline of every device, including:

- minimum password length
- screen lock
- auto-install of software updates
- auto-provisioning of software like 1Password
- absence of static SSH keys on the filesystem

We also use Fleet to investigate supply chain attacks, for example to see whether any laptops have been exposed to a malicious package or browser extension.

We chose Fleet because they are open source and a [transparent](https://fleetdm.com/better) company. In the same spirit, all of the policies we provision are stored in git at

These policies are also relevant for GDPR (see below).

## GDPR

For the purposes of GDPR, customers use PostHog in one of two ways:

- PostHog Cloud
- Self-hosting a hobbyist PostHog instance

If a customer is using PostHog Cloud, then PostHog is acting as **Data Processor** and the customer is the **Data Controller**. We have some GDPR obligations to the customer's end users here.

If a customer is self-hosting PostHog then they are both the **Data Processor** _and_ the **Data Controller** because they are responsible for their PostHog instance. We do not have access to any of their user data, so we do not have specific GDPR obligations to the customer's end users here.

### PostHog's obligations as a Data Processor

We have reviewed our architecture, data flows and agreements to ensure that our platform is GDPR compliant. PostHog Cloud does not directly interact with our customers’ end users, nor does the platform automatically collect personal data. However, our customers might collect and send personal data to PostHog for processing.

PostHog does not require personally identifiable information or personal data to perform product analytics, and we provide extensive controls for customers wishing to minimize personal data collection from their end users. We provide separate guidance for our customers on how to use PostHog in a GDPR-compliant way in our Docs.

**Technical and Organizational Measures ('TOMs')**

- We maintain an extensive security policies to ensure we are managing data responsibly - see above.
- We enter into Data Processing Agreements ('DPAs') with PostHog Cloud customers when requested - you can generate a DPA here. We maintain a register of all DPAs we have entered into.
- Customers can choose whether to host data on our AWS servers in the EU (eu-central-1 in Germany) or the US (us-east-1 in Virginia). If data transfer is required from the United Kingdom, EU, or EEA to our US based AWS environment, we rely on [EU Standard Contractual Clauses](https://docs.google.com/document/d/1reTUk6VTsTLo1ErNYn-Tdmj_ETo8QYNH6tNCaebDwpE/edit?usp=sharing) (SCCs).
- We are registered with the Information Commissioner's Office in the United Kingdom as Hiberly Ltd., which is the legal name for our UK entity.
- A list of sub-Processors is maintained as part of our DPA - we keep this to a strict minimum.
- Our [Data Processing Register](https://docs.google.com/spreadsheets/d/1HRBhfYINn8jAgwzggVfVH0ttaCfUC18SFAWHU1cjejg/edit#gid=1554885211) is available for viewing by any interested party upon request.

Charles Cook (VP Operations) is our assigned Data Protection Officer and is responsible for overseeing compliance. Customers can email privacy@posthog.com for any questions relating to GDPR or privacy more generally.

## CCPA

Under the California Consumer Privacy Act (CCPA), PostHog as a Service Provider to PostHog Cloud customers only. This is similar to the Processor definition under GDPR. We include a CCPA Addendum in our Privacy Policy.

We give all PostHog customers the tools to easily comply with their end users' requests under CCPA, including deletion of their data. We provide separate guidance for our customers on how to use PostHog in a CCPA-compliant way in our Docs.

We receive data collected by our customers from end-users and allow them to understand usage metrics of their products. We don't access customer end-user data unless instructed by a customer, and customer data is never sold to third parties. We do not have access to data collected by our customers who are using a self-hosted version of PostHog from end-users at all, unless they give us access to their instance.

## Pen tests

We conduct these annually, most recently in May 2026 - you can find the report in [our Trust Center](https://trust.posthog.com/?itemUid=2aafaddd-5329-45e2-a37e-cf6979191ad4&source=search).

## Responsible disclosure

Security vulnerabilities and other security related findings can be reported via our [vulnerability disclosure program](https://bugcrowd.com/engagements/posthog-vdp-pro) or by emailing security-reports@posthog.com. Valid findings will be rewarded with PostHog swag.

For information about current and past security advisories and CVEs, see our advisories & CVEs page.

## Fixing vulnerabilities in our own code

We import security findings in our own code from the AI pentesting services we use, currently Veria Labs and Parameter. Findings are triaged automatically, and true positives are forwarded to the product team that owns the code. They are collected in SecurityHog, and each team gets a weekly post in its Slack channel that lists the vulnerabilities found in the code it owns.

Each team fixes the findings for the code it owns. By default, the team's support hero picks these up alongside the normal support workload, but each team decides how to split the work. Critical and high severity findings must be fixed as soon as possible.

## Reporting phishing

If you receive a phishing email/text/whatsapp, it's useful to report it to the security team so that they can make other employees aware. Take a screenshot and post it in `#phishing-attempts`. You may be asked to forward the email to security-internal@posthog.com for further inspection.

## Secure communication (aka preventing social engineering)

We follow several best practices to combat social engineering attacks. See Communication Methods for more information.

## Impersonating users

To provide a great customer experience, PostHog employees may occasionally need to access customer data or log in as a user (i.e. *impersonate* them). We allow this access when it's necessary to deliver our service, following these guidelines:

1. **Only impersonate when there’s a clear, demonstrable benefit for the customer.**
   For example, to investigate an incident, resolve a support issue, or review a customer’s setup to give recommendations on how to use PostHog more successfully.

2. **Do not make any changes to a customer’s setup without explicit consent.**
   Exceptions to this are cases where we are reacting to incidents or bad configurations that are negatively impacting PostHog services in order to protect ourselves _and_ the customer.

3. **Ask for permission whenever possible.**
   While this isn’t always feasible, such as during an active incident, it’s best practice to inform the customer before accessing their account.
   When a customer raises a support ticket, we take this as consent to be able to impersonate their account and investigate based on the contents of the ticket. Customers will not be actively asked for permission by our support engineers when they are investigating a ticket, and the customer should inform us in the ticket if they explicitly do not wish for our support engineers to access their account.

4. **Use good judgment.**
   If you’re unsure whether impersonation is justified, or if a customer might object, either seek their consent or find another way to get the information (for example, by checking our internal PostHog instance).

### Impersonating users via MCP

The same rules apply when you connect the PostHog MCP server while logged in as a customer. Treat the OAuth connection and every MCP tool call as actions taken while impersonating them. Use read-only mode unless the customer has explicitly agreed to changes, only authorize the organization and project you need, and log out when you're finished. See handling customer issues for the steps.
