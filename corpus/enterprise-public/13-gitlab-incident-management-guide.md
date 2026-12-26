# [GitLab] 生产事故应急响应与复盘流程手册 (Incident Management)

- **所属企业 / Company**: GitLab Inc.
- **文档类别 / Category**: 事故与应急管理 (INCIDENT)
- **访问权限 / Access Level**: ALL_EMPLOYEES
- **官方原文来源 / Official Source**: https://handbook.gitlab.com/handbook/engineering/infrastructure-platforms/incident-management/
- **公开协议 / License**: CC BY-SA 4.0 (GitLab Public Handbook)
- **中文导览摘要**: 摘录自 GitLab 基础设施与运维手册，规定线上生产故障分级、事故指挥官（IMOC）响应流程、升级机制及事后根因复盘与跟进闭环。

---

## Incident Management Process

If you're a GitLab team member and are looking to alert Reliability Engineering about an availability issue with GitLab.com, please find quick instructions to report an incident here: Reporting an Incident.

If you're a GitLab team member looking for who is currently the Engineer On Call (EOC), please see the Who is the Current EOC? section.

If you're a GitLab team member looking for the status of a recent incident, please see the incident [board](https://gitlab.com/gitlab-com/gl-infra/production/-/boards/1717012?&label_name%5B%5D=incident). For detailed information about incident status changes, please see the Incident Workflow section.

If incident.io is down or otherwise unavailable, please follow what to do when incident.io is down.

## Incident Management

Incidents are **anomalous conditions** that result in—or may lead
to—service degradation or outages. These events require human
intervention to avert disruptions or restore service to operational status.
Incidents are _always_ given immediate attention.

The goal of incident management is to organize chaos into swift incident
resolution. To that end, incident management provides:

1. on-call arrangements for response teams to make sure that there are team members available to resolve incidents,
1. well-defined roles and responsibilities and workflow for members of the incident team,
1. control points to manage the flow information and the resolution path,
1. an incident review where lessons and techniques are extracted and shared

When an incident starts, the incident automation sends a message
in the correponding incident announcement channel
containing a link to a per-incident Slack channel for text based communication.
Within the incident channel, a per-incident Zoom link will be created.
The [GitLab for Slack app](https://docs.gitlab.com/user/project/integrations/gitlab_slack_application/)
(`@GitLab`) is automatically added to the channel of every incident that isn't marked private,
so responders can use [GitLab Duo](https://docs.gitlab.com/user/project/integrations/gitlab_slack_application/#gitlab-duo)
without inviting the app manually.
Additionally, a GitLab issue will be opened in the [Production tracker](https://gitlab.com/gitlab-com/gl-infra/production)

### Incident Management Lifecycle

At GitLab, we approach Incident Management as a feedback loop with the following steps:

1. **Preparation** — Documentation of process and relevant training for everyone who could be involved in an incident. This includes ensuring the appropriate monitoring and alerting is in place, and the right people are part of the on-call rotation.
1. **Identification** — Identifying a problem through instrumentation/alerting/monitoring, customer reports, team member reports, or security reports. Once identified, an incident is declared.
1. **Investigation** — Looking for the cause of an outage/service disruption and an initial determination of the impact, which informs the severity level.
1. **Containment** — Containing the impact and stabilizing the service as quickly as possible. Once containment is achieved, the incident is considered "mitigated".
1. **Remediation** — A more robust response to stabilizing the service. An incident is considered remediated, or "resolved", when all anomalous conditions are resolved.
1. **Recovery** — Improvements are made across testing and documentation. Corrective Actions that have been identified to prevent the incident from re-occurring or improve future response times may be started in this phase.
1. **Learnings** — Root Cause Analysis, Incident Reviews/retrospectives, and identifying further Corrective Actions. All of these feed into updating documentation and training in step 1, closing the feedback loop.

For an overview of how we monitor and alert, see the monitoring handbook page. Feature teams bring expertise in the services they own through their Tier 1 and Tier 2 on-call rotations. These replace the Development Escalation Process, which has been discontinued.

### Metrics

Incident performance is tracked against a set of target metrics (MTTR, % mitigated within 30 minutes, % internally detected, and others). Definitions, scope, and links to the dashboard are documented on the Incident Metrics page.

### Scheduled Maintenance

Scheduled maintenance that is a `C1` should be treated as an undeclared incident.

30-minutes before the maintenance window starts, the Engineering Manager who is responsible for the change should notify the SRE on-call, the Release Managers and the CMOC to inform them that the maintenance is about to begin.

Coordination and communication should take place in the Situation Room Zoom so that it is quick and easy to include other engineers
if there is a problem with the maintenance.

If a related incident occurs during the maintenance procedure, the EM should act as the Incident Manager for the duration of
the incident.

If a separate unrelated incident occurs during the maintenance procedure, the engineers involved in the scheduled maintenance should
vacate the Situation Room Zoom in favour of the active incident.

If brief periods of errors are expected during the scheduled maintenance, this
should also be communicated to our users through updates to relevant status pages. In order
to not count the duration of the maintenance as downtime towards our Service Level Agreement, we also need to [set the maintenance window](https://runbooks.gitlab.com/monitoring/set_maintenance_window/).

## Ownership

The Incident Lead role must be deliberately set for every incident. If you need help determining the owner of an incident, the EOC can help.
The Incident Lead can delegate ownership to another engineer or escalate ownership to the IM at any time.
There is only ever **one** owner of an incident and only the owner of the incident can declare an incident resolved.
At anytime the Incident Lead can engage the next role in the hierarchy for support. The Incident Lead role should always be assigned to the current owner.

## Incident Management Structure

At GitLab, our incident management framework distinguishes between two important concepts:

1. **Incident Response Roles**: These are the functional positions needed during incident response, defined by specific responsibilities and actions, regardless of who fills them. Currently, we have three defined roles: Incident Lead, Incident Responder, and Communications Manager.

2. **Response Teams**: These are the specific teams and rotations responsible for staffing these roles. Different response teams may cover different environments (for example, GitLab.com vs. Dedicated) or specialized functions.

Understanding this distinction helps clarify who does what during incidents and ensures proper coordination across our incident management processes.

 [Watch more about Incident Response Roles vs. Teams](https://youtu.be/vmK9-7roDFM)

## Incident Response Roles

Clear delineation of responsibilities is important during an incident. Quick resolution requires focus and a clear hierarchy for delegation of tasks. Preventing overlaps and ensuring a proper order of operations is vital to mitigation.

| **Role** | **Description** | **When Needed** |
| ---- | ----------- | ---- |
| **Incident Lead** | The owner of the incident who is responsible for the coordination of the incident response and will drive the incident to resolution. The Incident Lead should always be assigned the role in incident.io. | All incidents require an Incident Lead, which must be set purposefully per-incident. More information on choosing an Incident Lead can be found in the workflow section |
| **Incident Responder** | Performs technical investigation and mitigation. Responsible for the actual troubleshooting and resolving of the technical issues causing the incident. | All incidents |
| **Communications Lead** | Disseminates information to stakeholders and customers across multiple media. Manages external communications and status updates. | S1/S2 incidents or when significant communication is required |

## Response Teams

We make sure that there are team members available to resolve incidents by maintaining on-call schedules.

When on-call team members are paged, they join an incident and take on one of the incident response roles listed above.

Details of the on-call processes and policies are found in the on-call handbook pages.

Teams own building, deploying, and operating reliable services. Under GitLab's Act 2 R&D principles, feature teams own their services from first commit through healthy production, including on-call. The default is that the team that owns a service is the first responder for that service's alerts, as the Service Team Engineer On Call (STEOC), with the context, capacity, and authority to restore service when something breaks.

Site Reliability Engineering (SRE) focuses on infrastructure, automation, reliability engineering, and the practices that help product teams become effective service owners. The SRE Engineer On Call (EOC) is the first responder for shared infrastructure and platform services, the fallback for missed pages and gaps in coverage, and an escalation point when a service team needs help.

We are moving to this model service by service. Until a team has taken over the pager for its service through the Tier 2 path to Tier 1, the EOC remains the first responder for that service and escalates to the team's Tier 2 rotation.

Ownership includes the consequences of reliability. Error budgets stop feature work when a service's reliability falls below the agreed bar, and the owning team prioritizes the work that restores it.

Below is a summary of the on-call rotations that support incident resolution:

### Tier 1

On-Call rotations notified by automated systems:

| **Team** | **Primary Role** | **Function** | **Environment** | **Who?** |
| ---- | ---- | ----------- | ---- | ---- |
| **Engineer On Call (EOC)** | Incident Responder| Primarily serves as the initial Incident Responder to automated alerting for shared infrastructure and for services whose owning team is not yet on a Tier 1 rotation, and to GitLab.com escalations. Also the fallback and escalation point for service teams - expectations for the role are in the Handbook for oncall. The checklist for the EOC is in our [runbooks](https://gitlab.com/gitlab-com/runbooks/blob/master/on-call/checklists/eoc.md). There are runbooks designed to help EOC troubleshoot a broad range of issues - in the case where the runbooks are insufficient, the EOC will escalate by engaging the Incident Manager and CMOC. | GitLab.com | Generally an SRE and can declare an incident. Part of the "GitLab.com Production EOC" on call schedule in incident.io. |
| **Incident Manager On Call (IMOC)** |Incident Lead | Provides tactical coordination and leadership during complex incidents | GitLab.com | Rotation in [incident.io](https://app.incident.io/gitlab/on-call/schedules/01K77XZFD7X7E3W8T6GDVMKAFF) |
| **Service Team Engineer On Call (STEOC)** | Incident Responder | First responder to automated alerting for the services their team owns. This is the default for feature teams. | GitLab.com | Engineers from the team that owns the service. Rotations are listed on the Tier 1 page. |

In low severity incidents, paged individuals may play multiple roles. For example, in an S4 incident the EOC may both perform the duties of the Incident Lead and Incident Responder. As severity increases, it becomes more important to have single individuals playing these roles; individuals in Tier 2 will need to be paged.

### Tier 2

On-Call rotations notified by a human:

| **Team** | **Role(s)** | **Function** | **Environment** | **Who?** |
| ---- | ---- | ----------- | ---- | ---- |
| **Communications Manager On Call (CMOC)** | Communications Lead | Staffs the Communications Manager role | All environments | Generally a member of the support team at GitLab. |
| **Infrastructure Leadership** | n/a | Provides escalation support for high severity incidents, including keeping #cto updated. | All environments | A Staff+ or EM in the Infrastructure, Platform department. |
| **Subject Matter Expert (Tier 2 SME)**| Incident Responder |  Engineers with specific knowledge who can be brought in to support during incidents | GitLab.com / Dedicated | Engineers with specific knowledge |

## Role-Team Mapping

This table shows which teams typically fulfill which roles during incident response:

| **Role** | **Primary Team(s)** | **Alternative Team(s)** |
| ---- | ---- | ---- |
| Incident Lead | Varies by incident type (see Incident Lead | EOC, IMOC, Product Engineers |
| Incident Responder | STEOC for services with a service team Tier 1 rotation, otherwise EOC | EOC, Product Engineers, Other Subject Matter Experts |
| Communications Lead | CMOC | N/A |

## Detailed Role Responsibilities

### Incident Lead Responsibilities

The Incident Lead is responsible for ensuring that the incident progresses and is kept updated. This role is not set automatically and should be assigned based on the type of incident. For more guidance on assigning Incident Lead, check out the workflow section. The Incident Lead should feel empowered to engage other parties such as the EOC or IMOC as necessary.

See a more detailed breakdown of incident lead responsibilities.

### Incident Responder Responsibilities

An Incident Responder is anyone who contributes to the technical investigation and resolution of an incident. The primary responder is the on-call engineer from the team that owns the affected service (STEOC) where that team has a Tier 1 rotation, and the EOC otherwise. Any GitLab team member with relevant expertise may be called upon to assist.

See a more detailed breakdown of incident responder responsibilities

---

## Incident Follow-Ups & Remediation

This page documents the process for managing follow-up items from incidents.

## Terminology

- **Follow Up Item**: Action items, bugs, or improvements identified during an incident that need to be addressed after the incident is resolved.
- **Incident Lead**: The person responsible for coordinating the incident response and ensuring proper follow-up after resolution.
- **Corrective Action**: Any follow-up item from an incident — bugs, improvements, or process changes — aimed at preventing recurrence or reducing impact. All incident follow-up issues receive this label automatically.
- **InfraDev**: A priority label applied to follow-up issues that require urgently prioritized attention to support SaaS availability and reliability. Not all corrective actions are infradev issues — the label indicates the issue must be tracked and resolved per the InfraDev process.

## Default Issue Locations

We use different default projects for incident follow-up issues based on privacy requirements and team structure:

### GitLab.com Team

- **Default Location**: `gitlab-com/gl-infra/production-engineering`
- This project serves as the initial triage point for all follow-up items from GitLab.com incidents

### Dedicated Team

- **Default Location**: `gitlab-com/gl-infra/dedicated-follow-ups`
- This private project preserves confidentiality for customer-specific incidents

## Incident Lead Responsibilities

Incident Leads have the following responsibilities for managing follow-up items:

1. **During the Incident**:
   - Ensure all follow-up items are properly documented
   - Assign initial owners for each follow-up item where possible

2. **After the Incident**:
   - Review all automatically created follow-up issues within 1 business day
   - Verify that each issue has appropriate context from the incident
   - Ensure each issue is moved to the correct project for the team that will address it
   - Apply appropriate labels including team and group labels
   - Assign the issue to the correct team member or manager for triage

## Issue Triage Process

### For GitLab.com Incidents

1. Follow-up items are automatically created in `gitlab-com/gl-infra/production-engineering`
2. To attach an existing GitLab issue to an incident as a follow up instead of creating a new one, paste the issue's URL into the slack channel
3. The Incident Lead reviews each issue and:
   - For infrastructure issues: Apply appropriate infrastructure team labels
   - For application issues: Move to `gitlab-org/gitlab` using the `/move` command
   - For service-specific issues: Move to the appropriate service project (e.g., `gitlab-org/gitaly` for Gitaly issues)
   - For Runway issues: Move to `gitlab-com/gl-infra/platform/runway/team`

4. Apply appropriate group/team labels:
   - Engineering team issues should include the group label (e.g. `group::database`)
   - Infrastructure team issues should include the team label (e.g. `team::database`)

5. When moving an issue, ensure the `infradev` label is maintained on the issue

### For Dedicated Incidents

1. Follow-up items are automatically created in `gitlab-com/gl-infra/dedicated-follow-ups`
2. To attach an existing GitLab issue to an incident as a follow up instead of creating a new one, paste the issue's URL into the slack channel
3. The Incident Lead reviews each issue and:
   - Applies appropriate team labels
   - Ensures the issue has a clear owner
   - Maintains confidentiality by keeping customer-specific information in the private repository

4. Only move issues if the Dedicated team requires a different location (for example, if it's an issue that needs to be addressed by a team outside of the Dedicated organization)

## Tracking and Visibility

To ensure no follow-up items fall through the cracks:

1. **Weekly Triage**: The Production Engineering team performs a weekly triage of all open issues in the incident follow-up repositories to identify any untriaged items
2. **SaaS Availability Reviews**: The status of critical incident follow-up items is reviewed in SaaS Availability meetings
3. **Engineering Teams**: Engineering directors and managers are expected to regularly triage the `infradev` issues assigned to their teams

## Labels

The following labels are automatically applied to all incident follow-up issues in both repositories:

- `infradev`: Applied to all follow-up issues
- `corrective action`: Applied to all follow-up issues

Additional labels that should be manually applied:

- Team labels (e.g., `team::database`, `team::observability`)
- Group labels (e.g., `group::database`, `group::analytics`)

## Template and Issue Format

Follow-up issues contain:

1. A link to the original incident
2. A link to the Post Incident Review (PIR) if one has been created
3. Context from the incident
4. A description of the required action
5. Due date (if specified)

Incident Leads should ensure each issue contains:

- Clear acceptance criteria
- Sufficient context for someone unfamiliar with the incident to understand the issue
- Links to relevant logs, metrics, or other evidence from the incident

## References

- Engineering Workflow - InfraDev
- Product Processes - InfraDev
- Incident Management - Corrective Actions
