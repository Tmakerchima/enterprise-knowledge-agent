# [GitLab] 企业沟通规范与异步协作制度 (Communication & Confidentiality)

- **所属企业 / Company**: GitLab Inc.
- **文档类别 / Category**: 远程协作与运营 (REMOTE)
- **访问权限 / Access Level**: ALL_EMPLOYEES
- **官方原文来源 / Official Source**: https://handbook.gitlab.com/handbook/communication/
- **公开协议 / License**: CC BY-SA 4.0 (GitLab Public Handbook)
- **中文导览摘要**: 摘录自 GitLab 官方沟通手册，规范同步与异步沟通边界、会议效率原则、信息保密分级标准（SAFE/Internal/Public）与即时通讯准则。

---

## GitLab Communication Guidelines

We're an all-remote company that allows people to work from almost anywhere in the world. We hire great people across many locations, so it's important for us to practice clear communication in ways that help us stay connected and work more efficiently.

To accomplish this, we use asynchronous communication as a starting point and stay as open and transparent as we can by communicating through public issues, merge requests, and Slack channels.

We also place an emphasis on ensuring that conclusions of offline conversations are written down.

We communicate respectfully and professionally at all times.

## Effective & Responsible Communication Guidelines

1. **Assume Positive Intent.** Always begin with a position of positivity and grace.
1. **Kindness Matters.** You are looking at a screen, but you are really talking to a person. If you wouldn't say it to someone face to face, do not send it to them in a Slack message.
1. **Express Your Thoughts Responsibly and Inclusively.** We live in different locations and often have very different perspectives. We want to know your thoughts, opinions, and feelings on things. We also ask you to consider the guidelines around communicating potentially sensitive topics.
1. **Own It.** If you say it or type it, own it. If it hurts the company or an individual, even unintentionally, we encourage you to look at things from other points of view and apologize easily.
1. **Always Adhere to our Anti-Harassment Policy and [GitLab Code of Business Conduct and Ethics](https://ir.gitlab.com/governance/governance-documents/default.aspx).** Everyone should be comfortable in their work environment.

### Asynchronous communication

 Asynchronous communication is the art of communicating and moving projects forward *without* the need for additional stakeholders to be available at the same time your communique is sent.

 In distributed systems, async and sync communication aren't ideologies. They're tools, each with a job. Async messaging (queues, pub/sub, event streams) is how you scale. It decouples producers from consumers, absorbs bursty load, and lets services keep working when peers are slow or down. Sync calls (RPC, request/response) are how you coordinate when correctness depends on a fresh, agreed-upon answer right now: a payment authorization, a lock acquisition, a leader election. Build everything async and you get a system that scales beautifully but can't make a decision. Build everything sync and you get a system that's correct but brittle, where one slow node stalls the whole graph.

 The same pattern applies to how we work. Slack, docs, and GitLab issues are our async layer. They scale across timezones, create durable artifacts, and let people work without blocking on each other. That's most of the work, and it should be. But some decisions require a synchronous transaction. Aligning on a strategy shift, resolving a real disagreement, building trust with a new exec, debugging a problem where the context isn't yet legible enough to write down, these are the moments where the round-trip latency of async (a thread that takes four days and seventeen replies to converge) is worse than thirty minutes of sync. The failure mode of "async-only" is the same failure mode as an event-driven architecture with no synchronous endpoints. You get eventual consistency on decisions. Threads fork, context drifts, no one knows who decided what, and the work that needed a clean commit point becomes a slow-moving consensus problem instead.

 *Team Member Resource*: To learn more on when to use asynchronous and synchronous communication, review this full overview of async vs. sync with additional guidance.

### Everyone is a moderator

If you see something that concerns you in Slack, Issues, Merge Requests, Video, Emails or any other forum, we encourage you to respectfully say something directly to the individual in a 1:1 format.

If there is an issue to raise regarding someone's communication or conduct, team members should follow the process for raising communication concerns by sharing their concern with their manager or, if preferred, email Team Member Relations (teammemberrelations@gitlab.com) directly.

### Transparent Communication

As GitLab grows, multiple teams are working together to scale up our processes, policies and systems. Leadership DRIs also strive to make decisions that will directly or indirectly impact team members. In order to make sure we provide adequate communications on these incoming changes, the following communication matrix aims to provide guidance for both leadership and team member on what to expect for each type of change.

| Communication Type | Explanation of Why | Feedback Mechanism | Example |
|-----------|-------------|---------|---------|
| **Decision has already been made** | Within confines of SAFE, explain why this decision was made, and "What prompted you to make this decision" | Provide a link to an issue or similar where feedback can be submitted but with the understanding that the decision may not change in the near future | GitLab's New Operating Model |
| **Intent/Proposal discussion** | "Why" is explained in detail, with data where possible. Include "What are we looking for, Problem to solve, Here are all the options, go deeper" – what do you expect from others (based on what they can influence) | Provide a link to the issue or similar where feedback can be provided. Also share timeline by when feedback is gathered and provide updates on decision making process | Moving Friends and Family to End of Year (we've seen problems with XYZ so we'd like to move to end of year, and would like feedback on these specific / more targeted areas) |

### Communicate directly

When working on a problem or issue, communicate directly with the people you need support from rather than working through reporting lines. Direct communication with the people you need to collaborate with is more efficient than working through your manager, their manager, or another intermediary.
Escalate to management if you are not getting the support you need.

### Communicating When Using Generative AI Tools

1. **Own your output**: You are responsible for the accuracy, appropriateness, and value of any content you share, regardless of how it was created. As the ultimate author, you should read, understand, and refine comments, code or other artifacts before asking others to review.
   - **Verify before sharing**: AI can generate plausible but incorrect information. Always verify facts, code functionality, and technical details before posting.
   - **Use inclusive language**: Review AI outputs for bias and ensure they align with our Diversity, Inclusion & Belonging value.
   - **Keep broadcasts short**: AI tools can generate verbose and repetitive content. Edit for brevity and clarity, especially in one-to-many communications. Optimize for efficiency for the right group. Consider your audience's time when deciding what to share.
1. **Protect confidential information**: Be aware of Data Classification Standards for the data and AI tooling you're using. Use only approved internal tools for sensitive content.
1. **Maintain authenticity**: Ensure your communications reflect genuine human judgment and align with our values. This is especially important in customer interactions and when providing feedback.
1. **Don't use AI disclosure to deflect responsibility**: Consider your intent before mentioning AI use. Transparency should add value, not serve as a disclaimer reducing your accountability. If you're mentioning it to hedge against errors, your content may not be ready to share.

AI tools can enhance efficiency, but they don't reduce your responsibility to communicate effectively and professionally.

If you're a recipient of content you think falls short of this guidance (sometimes called "AI slop"), operate on our principles of "assume positive intent", "negative feedback is 1-on-1", and "give feedback effectively".

## Communicating Potentially GitLab Sensitive Topics

(This guidance supplements and overlaps with GitLab's SAFE Framework, the guidance on the use of the internal handbook, and the additional guidance on this page. We ask our team members to consider the factors below in their communication. )

As GitLab matures, we want to continue to foster discussion while evolving our communication guidelines so that topics that are potentially GitLab sensitive are discussed in appropriate forums. This is particularly relevant as team members heavily leverage async modes of communication including merge requests, issues and epics, and in Slack communication.

Words have impact long after they are written, and even when you're communicating internally, the manner in which you speak with one another should be viewed through an external lens. For additional information, please review our Guidelines for communicating effectively and responsibly through text.

### Confidentiality levels

At GitLab, we are public by default, but some information is classified as internal or limited access. Please see the confidentiality levels handbook page for details on this.

### Examples of Potentially GitLab Sensitive Topics

1. Team member data (individual performance, start dates, departures)
1. Violations, or potential violations, of policies and/or local rules and regulations
1. Customer or partner information (logos, trademarks, spend)
1. Material nonpublic information

The above examples overlap with the GitLab's SAFE Framework examples. We recommend you to further review that page for more information and context.

### What are the risks?

1. **Legal risk:** These are the risks that arise from regulations and laws that govern GitLab or the market in which it operates. This includes, but is not limited to, content that would compromise a GitLab team member, customer, or user's personal data and/or privacy.
1. **Morale risk:** Raising GitLab sensitive topics that may be misinterpreted without the opportunity to ask clarifying questions can create risk to team culture and/or morale.
1. **PR risk:** Remember that anything you document could ultimately be shared/viewed externally. Consider that a discussion in a public MR or issue is a demonstration of our values to those outside of GitLab who are looking to learn more about how we collaborate.

We encourage communicating risks to GitLab, its team members, or customers in a synchronous 1:1 setting.

## Determining Which Communication Forum To Use

The table below outlines an overview of different communication forums at GitLab, and the considerations team members should think through related to potentially GitLab Sensitive topics when determining which forum to leverage.

| Communication Forum | When To Utilize |
| ---------- | ---------- |
| Use the internal Handbook aligned with the guidelines | When you want to document information for team members that is internal-only, including not public and not limited access |
| External MR/issue (not confidential) | For discussion and collaboration when there is no risk suspected or identified (directly or later) and it doesn't fall into not public category |
| Internal MR/ confidential issue | For discussion and collaboration when there is no risk suspected or identified but adhering to things that are internal-only, not public, SAFE Framework/General Communication Guidelines |
| Your Manager, DRI and/or Legal | For discussion and collaboration when in doubt about potential risk and you want to review if there's a potential risk |
| DRI | For discussion and collaboration when there's a risk suspected or identified, communicate directly with the DRI verbally via Zoom. Examples include issues where Limited Access applies or it covers a change to People Process/policy. |
| People Group (your People Business Partner or Team Member Relations) | For discussion and collaboration when there's a risk suspected or identified, a policy violation, and/or it's a private matter |
| [GitLab's Whistleblower policy](https://drive.google.com/drive/folders/1kB3k5FRnR3OUBP0Eyo3SxxyPKeiRFfUk) | For flagging a situation that is a violation as set out in the policy |

When in doubt, you can reach out to your People Business Partner and/or your leadership team  directly.

### Organization code names

Please see our Project names section.

## Internal communication

Internal communication is any work related communication at a company.
Internal Communication includes team member conversations, wider team discussions, or internal announcements to the company or targeted outreach to select internal audiences.
At GitLab, everyone can contribute to the effectiveness of Internal Communications to support aspects of GitLab culture, such as intentional transparency and engaging people in open dialogue.

Since we believe that all team members must be Managers of One, most communication is handled by the relevant group, but we know that some communications are more sensitive and contentious than others.
In those cases, the DRIs may want to engage the Internal Communications function.

---

## Sync vs. Async Culture

In distributed systems, async and sync aren't ideologies. They're tools, each with a job. Async messaging (queues, pub/sub, event streams) is how you scale. It decouples producers from consumers, absorbs bursty load, and lets services keep working when peers are slow or down. Sync calls (RPC, request/response) are how you coordinate when correctness depends on a fresh, agreed-upon answer right now: a payment authorization, a lock acquisition, a leader election. Build everything async and you get a system that scales beautifully but can't make a decision. Build everything sync and you get a system that's correct but brittle, where one slow node stalls the whole graph.

The same pattern applies to how we work. Slack, docs, and GitLab issues are our async layer. They scale across timezones, create durable artifacts, and let people work without blocking on each other. That's most of the work, and it should be. But some decisions require a synchronous transaction. Aligning on a strategy shift, resolving a real disagreement, building trust with a new exec, debugging a problem where the context isn't yet legible enough to write down, these are the moments where the round-trip latency of async (a thread that takes four days and seventeen replies to converge) is worse than thirty minutes of sync. The failure mode of "async-only" is the same failure mode as an event-driven architecture with no synchronous endpoints. You get eventual consistency on decisions. Threads fork, context drifts, no one knows who decided what, and the work that needed a clean commit point becomes a slow-moving consensus problem instead.

Async is one of GitLab's real strengths, and we're not walking away from it. A durable record of what's going on is a competitive advantage most companies don't have and can't easily build, and it's even more valuable now that agents can use that context. I want to protect it.

The world we're building for now demands that we get better at sync than we've ever been. Speed matters more in the agentic era than it did in the era we built our async culture in. The companies that will win the next decade are the ones that can decide fast, align fast, and ship fast. We built the async muscle. Now we build the sync one. One isn't a substitute for the other.

Building trust with each other and with our teams takes real time together. In a completely async culture, new hires at all levels were telling us they feel lonely when they start. They lack context, they're pointed at things to "go read and figure out," and the human connection that helps a new person actually absorb a company's culture isn't there. That's a problem, and we need more than coffee chats to fix it. In some cases, we've conflated "async-first" with "you're on your own," and that's not what async was ever supposed to mean. We can do better, and I encourage each of us to revisit how we bring new team members along, with more deliberate sync time, mentorship, and the kind of context transfer that genuinely only happens in conversation.

One last thing before I get prescriptive: sync time is not a substitute for prep. If you walk into a meeting without reading the agenda or the pre-read, you're not doing sync, you're just not prepared for the meeting. That's a fair critique and it's on all of us, myself included, to hold the bar there.

So let me make this concrete. Here's what I'd ask all of us to hold ourselves to:

## Async — do

- Default here for status, FYIs, decisions with clear context, proposals, and anything that benefits from being searchable later
- Write the issue, doc, or thread as if the reader has none of your context, because they don't. Use AI tools to make the content as simple, concise, and consumable as possible.
- Tag decision owners explicitly and set a "respond by" date so threads don't drift
- Close the loop in writing once a decision is made, even if it was made in a meeting
- Use documents for content that requires a narrative like proposals or memos. Use GitLab issues for work that has a lifecycle, and use Slack for ephemeral coordination
- Read the full content before replying, use AI tools for summarizations. Async breaks down when people respond to the subject line

## Async — don't

- Don't use async to avoid a hard conversation that needs a real exchange
- Don't let a thread run for a week when a 20-minute call would resolve it
- Don't post a wall of text and expect engagement; if it's that long, it needs a TL;DR and a clear ask
- Don't confuse "I sent a message" with "we aligned"

## Sync — do

- Use it for decisions under ambiguity, conflict resolution, building trust with new people, and brainstorming where the ideas aren't formed enough to write down
- Spend real sync time bringing new team members up to speed. Walk them through the context, introduce them to people, answer their questions in conversation. "Go read the handbook" is a starting point, not an onboarding plan
- Send the agenda and pre-read ahead, with the decision or outcome you're driving toward stated explicitly
- Expect attendees to come prepared; if more than a couple haven't read the pre-read, end the meeting and reschedule
- Capture the decision and owners in writing within 24 hours, in the relevant issue or doc, so the sync output becomes async durable
- Keep the invite list tight; optional means optional

## Sync — don't

- Don't run a meeting to share information that could've been a doc
- Don't use sync as a substitute for thinking; if you haven't formed a view, write first, meet second
- Don't let recurring meetings outlive their purpose. Kill them or shrink them every quarter
- Don't treat showing up as your contribution. Prep is required to participate; contributing to achieving the meeting objective is your contribution
- Remove yourself from meetings where you don't have anything to contribute, and treat others' time as sacred as your own

We built the async muscle that scaled GitLab to where we are. The next chapter requires us to build the sync muscle in balance with async that will let us move at the speed the agentic era demands. A high-performing team, just like high-performing software, has to do both well.

---

## Confidentiality Levels

## Public by default

At GitLab, we are public by default, but some information is classified as internal or limited access. This page provides details on confidentiality levels.

## Not public

We make things public by default because transparency is one of our values.
Some things can't be made public and are either internal to the company or have limited access even within the company.
If something isn't listed in the sections below please refer to Security's Data Classification Standard and Legal's SAFE Framework in the Handbook for additional guidance.

### Internal

Some things are **internal** to GitLab team only. In instances where a topic should only be accessible to team members, but otherwise the content would be in the public handbook, then this information should instead be added to GitLab's [Internal Handbook](https://internal.gitlab.com/). Background on the internal handbook can be found in the public handbook. It is okay to refer to the public handbook or the internal and public handbooks in aggregate as "the handbook." The Internal Handbook should always be referred to as the "Internal Handbook."

The following items are internal:

1. Security and abuse vulnerabilities are not public since they would allow attackers to compromise GitLab installations. We do make them public after we remediated a vulnerability. Issues that discuss how to improve upon the security posture of an implementation that is working as intended can be made public, and are often labeled as feature proposals. Security and abuse implementations that detect malicious activities cannot be made public because doing so would undermine our operations.
1. Financial information, including revenue and costs for the company, is confidential because we are a public company and, as such, need to limit both the timing and content of financial information as investors will use and rely on it as they trade in GitLab stock. Anything that is a first step to constructing a profit should be kept confidential. Examples include:
   - The specific IACV of an opportunity
   - Total monthly cash inflow/outflow for GitLab.com
   - Spend of more than 10%
   - A department's cost
   - Team member retention (analysts may make business assumptions based on this)
   - The Sales pipeline
   - Net and gross retention KPIs. Only the actual numbers can't be public. Other details, such as the goal and their calculation, may be public.
1. All external communications about any financial information should be in line with the company's SAFE Guidelines and Social Media Policy. If you have any questions please reach out via the [#Safe](https://gitlab.slack.com/archives/C01UZQ63WFQ) Slack channel.
1. Deals with external parties like contracts and approving and paying invoices.
1. Content that would compromise a GitLab team member, customer, or user's personal data, as defined in our Privacy Terms. Examples of compromising content include personal (not GitLab assigned) contact information, location data, online identifiers, employment information, government IDs, financial information, or sensitive data elements related to health, religion, race/ethnicity, political status, or sexual orientation.
1. Legal discussions are not public due to the purpose of Attorney-Client Privilege.
