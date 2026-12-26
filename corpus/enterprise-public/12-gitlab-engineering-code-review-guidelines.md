# [GitLab] 研发代码评审流程与质量标准 (Code Review Guidelines)

- **所属企业 / Company**: GitLab Inc.
- **文档类别 / Category**: 研发规范与代码评审 (ENGINEERING)
- **访问权限 / Access Level**: ALL_EMPLOYEES
- **官方原文来源 / Official Source**: https://handbook.gitlab.com/handbook/engineering/workflow/code-review/
- **公开协议 / License**: CC BY-SA 4.0 (GitLab Public Handbook)
- **中文导览摘要**: 摘录自 GitLab 官方研发工作流手册，详细定义 Merge Request 代码评审流程、Reviewer/Maintainer 职责、评审时效 SLA 与质量检查清单。

---

## GitLab Code Review Guidelines

## Overview

Every merge request gets the review its risk calls for, as described in Risk-based review. You should get familiar with and follow our [Code Review Guidelines](https://docs.gitlab.com/ee/development/code_review.html).

These guidelines also describe who would need to review, approve and merge your, or a community member's, merge request. They also describe the review response time SLO's team members have to abide by.

## Risk-based review

We are moving to risk-based code review for code that is not in scope for SOX or other compliance controls. The review a merge request needs depends on its risk, not on one rule for every change:

| Risk | Review needed |
| ---- | ------------- |
| Low | No human review. The change merges once GitLab Duo's findings are addressed and all required checks pass. |
| Medium | One human reviewer. We are moving toward allowing the engineer who steered the agent that wrote the change to be that reviewer. Until the agent review requirements are updated, nobody may approve a change they wrote or directed an agent to write. |
| High | A second, independent human reviewer. High-risk changes include database schema changes and material changes to authentication, authorization, billing, secrets, customer data, or public API contracts. |

At every risk level, the required checks are:

- A green pipeline.
- Clean security scans.
- Test coverage of close to 100% of changed lines.
- Functional tests for new behavior.

Changes subject to SOX or other compliance controls keep their required reviews and approvals, and the changes listed under Maintainer that a person must always approve still need that approval.

Today, the MR Risk Labeler rates merge requests as low, medium, or high risk in `gitlab-org/gitlab` and other onboarded projects, and low-risk changes there can already merge without a human review. As evidence of safety accumulates, we will grow the low-risk lane and bring more projects onto it. Where the requirements elsewhere on this page differ from the model above, those requirements apply until they are updated.

As part of this change, we are expanding the set of engineers eligible to approve as code owners to every engineer, and we are working toward a review cycle time of 24 hours or less.

## Values

Every reviewer at GitLab must strive for our reviewer values.

## Reviewer

All GitLab engineers can, and are encouraged to, perform a code review on merge requests of colleagues and community contributors. If you want to review merge requests, you can wait until someone assigns you one, but you are also more than welcome to browse the list of open merge requests and leave any feedback or questions you may have.

You can find someone to review your merge requests by looking on the team page, or on the list of GitLab Engineering Projects, both of which are fed by YAML files under `data/team_members/person/*`.

You can also help community contributors get their merge requests ready, by becoming a Merge Request Coach.

All engineers can review merge requests, but only maintainers can accept them, except for low-risk changes that merge without a human approval under risk-based review. Maintainers may delegate the approving review to an independent review agent under the requirements below.

### Managing Review Assignments Before PTO

Before taking paid time off, reviewers should:

- Check all MR reviews assigned to you on your last working day before PTO
- Respect the review SLO by either:
  - Leaving a message on the MR with your PTO dates and expected return
  - Reassigning the review to another available reviewer
- If you're unable to complete a review before your PTO begins, notify the MR author directly

This ensures merge requests don't become blocked during your absence.

## Maintainer

Maintainers are GitLab engineers who are experts at code review, know the GitLab product and codebase very well, and are empowered to accept merge requests in one or several GitLab Engineering Projects.

A maintainer may delegate merge-request review and approval to an independent review agent. A separate assessment agent, deterministic rules, or both must evaluate each merge request against maintainer-approved risk criteria and record the decision and rationale. The maintainer remains accountable for the delegation.

Meeting the risk criteria alone does not qualify a merge request for agent approval. Before an agent approves a merge request, the eligibility evaluator must also verify:

- The author and source project meet the trust-boundary requirements.
- The repository and merge request satisfy the controls required for the assigned risk tier.
- Qualified, independent review agents cover every domain affected by the change.

The evaluator must record these results for the merge request's current commit. If any check fails or lacks evidence, an independent human must approve the change. New commits invalidate the eligibility decision.

Authors must not control the assessment criteria, assessment configuration, or review agent configuration used for their own changes. Authors must not direct the independent review. Nobody may approve a change they wrote or directed an agent to write.

Existing requirements for human review or approval remain unchanged. A person must approve:

- Changes subject to SOX or FedRAMP controls.
- Contributions from the wider community.
- Changes for which law, regulation, or contract requires explicit human approval.

When in doubt, require human approval and consult the Compliance team.

Automated assessments must not override these requirements.

To define the risk criteria, use:

- The Crawl-Walk-Run framework.
- The permission tiers for AI actions.
- The guidance to match scrutiny to impact.

The maintainer must document and approve the following in the project:

- The risk criteria that determine which changes qualify for agent approval.
- The assessment agent, deterministic rules, or combination used to evaluate changes.
- The independent review agent and its configuration.
- The accountable maintainer.
- The deadline for human review of merged changes that received no human approval.

Each assessment must record the versions of the criteria, rules, and agent configurations used.

Assessment and review agents must load their instructions from the protected default branch. A person must approve changes to assessment criteria, deterministic rules, agent instructions and configurations, CODEOWNERS, or approval rules.

When one agent writes a change and another approves it, the accountable maintainer must review the merged change within the documented deadline and record the findings.

Every project should have at least two maintainers, but most should have more. Some projects have separate maintainers for different specialties. For example, [the main GitLab codebase](https://gitlab.com/gitlab-org/gitlab) has separate maintainers for frontend, backend, and database.

Great engineers are often also great reviewers, but code review is a skill in and of itself and not every engineer, no matter their seniority, will have had the same opportunities to hone that skill. It's also important to note that a big part of being a good maintainer comes from knowing the existing product and codebase extremely well, which lets them spot inconsistencies, edge cases, or non-obvious interactions with other features that would otherwise be missed easily.

Becoming a reviewer/maintainer means you are taking on a broader responsibility beyond your immediate group. Your available capacity should be adjusted accordingly to make room for you to work effectively. There is no strict formula for this as each project comes with a different workload, but do make sure to discuss this with your manager to avoid burnout and to ensure your manager understands how this may impact your team's capacity.

To protect and ensure the quality of the codebase and the product as a whole, people become maintainers only once they have convincingly demonstrated that their reviewing skills are at a comparable level to those of existing maintainers.

As with regular reviewers, maintainers can be found on the team page, or on the list of GitLab Engineering Projects.

### Senior+ Maintainers

For senior+ engineers, being a maintainer is part of their job family unless they have discussed with their manager or Team Member Relations in line with our reasonable accommodation process. Any of the engineering projects considered as part of the product are suitable, provided the individual has been a contributor and an active reviewer of the project. Effective 2022-08-01, we use the following table for the timeframe expectations of maintainership:

| Description | Timeframe |
| ----------- | --------- |
| Intermediate Engineers | Maintainership is optional |
| Existing Senior+ Engineer | Existing senior+ engineers who are not already maintainers are encouraged to complete the trainee program in support of our team's productivity and motivation. There is no expected completion timeframe of the trainee program. |
| Newly hired Senior+ | During onboarding, newly hired senior+ engineers will be asked to become trainee maintainers. We expect their maintainership to be complete within 12 months of their onboarding completion. |
| Promotions to Senior | For engineers moving into the Senior role, we expect that they have already become a maintainer prior to promotion. |

As code owner eligibility expands to every engineer under risk-based review, maintainership will no longer be the main route to approving changes. We will revise these expectations, the maintainer process, and the maintainer ratio target to match. Until then, they apply as written.

### Meeting the reviewer/maintainer

Communication happens easier when you are familiar with the person reviewing the code. Take opportunities (for example coffee chats) to get to know reviewers to break the ice and facilitate future communication.

### How to become a project maintainer

**This applies specifically to backend, frontend and database maintainers. Other areas (docs, etc.) may have separate processes documented below.**

Before considering maintainership, first you should be a contributor. You should have made at least a few feature or maintenance contributions to the project before you can become a trainee maintainer. These contributions should be complex enough to give you an understanding of the project's unique domain and design.

#### Maintainership check-ins and mentorship

Interested reviewers should check in regularly with their manager/mentor to discuss progress towards maintainership and review any recent detailed reviews, for example during their 1-on-1s. Reviewers are encouraged to also seek out a maintainer mentor for further perspective on their reviews. Reviewers are encouraged to think of their eligibility for maintainership in the terms of "I could be ready at any time to be a maintainer as long as it is justified".

You can also open a **trainee maintainer issue** using this [template](https://gitlab.com/gitlab-com/www-gitlab-com/-/tree/master/.gitlab/issue_templates/trainee-maintainer.md) allowing you to build up examples that will translate into your final merge request.

#### Merge request feedback for reviewers

After each review is complete, the reviewer should write up a justification about why they believe the merge request is ready to merge. This justification is then reviewed by the maintainer and if the maintainer agrees with the justification they should add a 👍 reaction to the comment, even if they have additional non-blocking comments. The maintainer should leave a comment highlighting any blocking concerns that were missed in the initial review.

#### Maintainership nomination process

At any time, the manager/mentor may choose to open a merge request, adding the reviewer as a maintainer. This merge request should have a justification from the manager/mentor as to why the reviewer should become a maintainer. You are also welcome to open this merge request yourself at any time. There are [merge request templates available](https://gitlab.com/gitlab-com/www-gitlab-com/-/tree/master/.gitlab/merge_request_templates) to help you with the content and steps.

#### Pre-requisites for Maintainership

Before opening the merge request, the author should:

1. Review justifications for several of the reviewer's recent merge requests.
1. Reach out to at least two of the maintainers privately for feedback on the reviewer. The reviewer may have some suggestions on who these maintainers could be.

#### Request Maintainership feedback

Before merging, the manager/mentor should:

1. Mention the maintainers from the given specialty and ask them to provide feedback to the manager/mentor directly. Emphasize that any negative feedback should be communicated privately to the manager/mentor, not in the merge request. This is inline with our Collaboration value that Negative feedback is 1-1. Refer to the additional guidance for managing negative feedback.
1. Leave the merge request open for 1 week, to give the maintainers time to provide feedback to the manager/mentor.
1. Have at least 2 approvals from existing maintainers.

#### Managing negative feedback

**If the manager/mentor receives private feedback indicating the reviewer is not ready to become a maintainer**:

1. The manager/mentor should review the concerns raised and decide whether it's substantial enough to close the merge request.
1. The manager/mentor could then close the merge request with a comment about there being feedback for the reviewer to work on, but keep the feedback confidential.
1. The manager/mentor would provide the feedback directly to the reviewer in a one-to-one conversation. This approach allows the reviewer to address the gaps before being re-submitted for maintainer status. The earlier the manager/mentor can solicit and receive this feedback, the better.

Handling disagreements in maintainer readiness:

The manager/mentor should seek to understand any concern raised by a current maintainer when they disagree with a trainee maintainer's readiness or qualifications. Use the following guidelines to determine if a single disapproval should veto approvals received in favor of the trainee maintainer.

1. In keeping with other values, the maintainer's concern(s) should not be personal or prejudicial.
1. The maintainer's concern(s) must be consistent with the [Responsibilities of a Maintainer](https://docs.gitlab.com/ee/development/code_review.html#the-responsibility-of-the-maintainer).
1. The maintainer's concern(s) should be grounded in fact that:
1. the trainee maintainer consistently does not perform [MR reviews in a conventional manner](https://docs.gitlab.com/ee/development/code_review.html#reviewing-a-merge-request), or
1. the trainee maintainer has consistently been irresponsible in ensuring our code quality and standards as isolated incidents are expected in the training process.

In order to better inform a decision, the manager should privately reach out to 2 existing maintainers without sharing any personal information regarding the feedback. The manager is ultimately responsible for the readiness of the trainee maintainer and owns the decision to entrust the trainee maintainer with maintainer responsibilities.

#### Maintainership approval

After merging, the manager should:

1. Announce this change in the applicable channels listed under Slack section of the engineering communications handbook and `#backend_maintainers`/`#frontend_maintainers` and `#backend`/`#frontend`.
1. Post an update in the **Engineering Week-in-Review document**. The agenda is internal only, please search in Google Drive for 'Engineering Week-in-Review'.
