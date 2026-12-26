# [Atlassian] 官方事故应急管理与无指责复盘手册 (Incident Management Handbook)

- **所属企业 / Company**: Atlassian Corporation
- **文档类别 / Category**: 事故与应急管理 (INCIDENT)
- **访问权限 / Access Level**: ALL_EMPLOYEES
- **官方原文来源 / Official Source**: https://www.atlassian.com/incident-management/handbook
- **公开协议 / License**: Official Public Handbook (Atlassian Corporation)
- **中文导览摘要**: 摘录自 Atlassian 官方公开的《Incident Management Handbook》，系统阐述企业级生产事故响应框架、事故角色协作及无指责事后复盘（Blameless Postmortems）实践。

---

## Incident Management Handbook Overview

## Atlassian Incident Handbook

Teams running tech services today are expected to maintain 24/7 availability.

When something goes wrong, whether it's an outage or a broken feature, team members need to respond immediately and restore service. This process is called incident management, and it’s an ongoing, complex challenge for companies big and small.

We want to help teams everywhere improve their incident management. Inspired by teams like Google, we've created this handbook as a summary of Atlassian's incident management process. These are the lessons we've learned responding to incidents for more than a decade. While it’s based on our unique experiences, we hope it can be adapted to suit the needs of your own team.

### Get the handbook in print or PDF

We've got a limited supply of print versions of the Incident Management Handbook that we're shipping out for free. Or download a PDF version.

Get the handbook

We want to help teams everywhere improve their incident management. Inspired by teams like Google, we've created this handbook as a summary of Atlassian's incident management process. These are the lessons we've learned responding to incidents for more than a decade. While it’s based on our unique experiences, we hope it can be adapted to suit the needs of your own team.

### Who is this guide for?

If you're on a development or operations team that looks after internet services for customers who require 24/7 availability, this handbook is for you.

### What is an incident?

We define an incident as an event that causes disruption to or a reduction in the quality of a service which requires an emergency response. Teams who follow ITIL or ITSM practices may use the term major incident for this instead.

An incident is resolved when the affected service resumes functioning in its usual way. This includes only those tasks required to restore full functionality.

The incident postmortem is done after the incident to determine the root cause and assign actions to ensure it is addressed before it can cause a repeat incident.

### Our incident values

A process for managing incidents can't cover all possible situations, so we empower our teams with general guidance in the form of values. Similar to Atlassian's company values, our incident values are designed to:

Guide autonomous decision-making by people and teams in incidents and postmortems.

Build a consistent culture between teams of how we identify, manage, and learn from incidents.

Align teams as to what attitude they should be bringing to each part of incident identification, resolution, and reflection.

Stage

Incident Value

Related Atlassian Value

Rationale

1. Detect

Atlassian knows before our customers do

Build with Heart and Balance

A balanced service includes enough monitoring and alerting to detect incidents before our customers do.

The best monitoring alerts us to problems before they even become incidents.

2. Respond

Escalate, escalate, escalate

Play, As a team

Nobody likes being woken up and we don’t take the responsibility lightly. But people understand that occasionally they will be woken for an incident where it turns out they aren't needed. What’s usually harder is waking up to a major incident and playing catch up when you should have been alerted earlier.

We won't always have all the answers, so "don't hesitate to escalate."

3. Recover

Shit happens, clean it up quickly

Don't!@#$ the Customer

Our customers don't care why their service is down, only that we restore service as quickly as possible.

Never hesitate in getting an incident resolved quickly so that we can minimise impact to our customers.

4. Learn

Always Blameless

Open Company, No Bullshit

Incidents are part of running services. We improve services by holding teams accountable, not by apportioning blame.

5. Improve

Never have the same incident twice

Be the change you seek

Identify the root cause and the changes that will prevent the whole class of incident from occuring again.

Commit to delivering specific changes by specific dates.

### Tooling requirements

The incident management process described here uses several tools that are specific to Atlassian and can be substituted as needed:

Incident tracking - every incident is tracked as a Jira issue, with a followup issue created to track the completion of postmortems (Atlassian uses a heavily customized version of Jira Software for this).

Chat room - a real-time text communication channel is fundamental to diagnosing and resolving the incident as a team.

Video chat - for many incidents, team video chat like Blue Jeans can help you discuss and agree on approaches.

Alerting system - a tool such as OpsGenie manages on-call rotations and escalations.

Documentation tool - we use Confluence for our incident state documents and sharing postmortem via blogs.

Statuspage - communicating status with both internal stakeholders and customers through Statuspage helps keep everyone in the loop.

### Incident tracking

Every incident is tracked as a Jira issue, with a followup issue created to track the completion of postmortems. The process in this handbook references our heavily customized version of Jira Software.

Incident issues are typically created by a support engineer in response to a customer ticket or by a developer recognizing a monitoring alert as being an incident. We urge people to create an issue if they're worried about something, rather than wait to escalate it.

In Jira, we have a simple workflow to track incidents through the resolution stage and to record all important actions taken during the incident response.

### Incident manager

Each incident is driven by the incident manager (IM), who has overall responsibility for and authority for the incident. This person is indicated by the assignee on the incident issue. The incident manager is empowered to take any action necessary to resolve the incident, which includes paging anyone in the organization and keeping those involved in an incident focused on restoring service as quickly as possible.

The incident manager is a role, rather than an individual on the incident. The advantage of defining roles during an incident is that it allows people to become interchangeable. As long as a given person knows how to perform a certain role, they can take that role for any incident.

### Get the handbook in print or PDF

We've got a limited supply of print versions of the Incident Management Handbook that we're shipping out for free. Or download a PDF version.

Get the handbook

## Recommended for you

TUTORIAL

### Setting up an on-call schedule with Opsgenie

In this tutorial, you’ll learn how to set up an on-call schedule, apply override rules, configure on-call notifications, and more, all within Opsgenie.

Read this tutorial

### How we respond to an incident

Here's Atlassian's process for responding to incidents, from our handbook. Learn the steps an incident manager takes from detection to resolution.

Read this article

### Learn more about Incident Management

Find more Incident Management guides and resources in this hub.

Read more

---

## Incident Response Process

## Responding to an incident

Key takeaways: Atlassian’s incident response process runs in ten steps — detect, raise, open comms, assess, send initial comms, escalate, delegate, send follow-up comms, review, resolve— driven by an incident manager from the moment a ticket is logged until business impact ends.

What it is: A repeatable playbook built on a Jira incident ticket as the source of truth, a chat channel and video bridge named for it, a shared incident state document, severity levels that decide who gets paged, and Statuspage for internal and external comms.

Why it matters: Clear command, named channels, and a written timeline are what keep a response coordinated under pressure and give the postmortem something to work from.

How Jira Service Management helps: Provides incident records, on-call alerting and escalation, chat and video integration, and links to Statuspage and postmortems, so the process runs from one platform.

The following sections describe Atlassian's process for responding to incidents. The incident manager (IM) follows this series of steps to guide the incident from detection to resolution. Each step below is its own section; together they're the playbook our incident managers follow.

### Detect

People at your company can become aware of incidents in many ways. They can be alerted through monitoring, customer reports, or their own observation. However, an incident occurs, the first step the team takes is logging an incident ticket (in our case, a Jira issue).

### Get the handbook in print or PDF

We've got a limited supply of print versions of the Incident Management Handbook that we're shipping out for free. Or download a PDF version.

Get the handbook

We use an easy-to-remember short URL that redirects Atlassians to an internal Jira Service Management portal. Atlassians can check whether an incident is already in progress by viewing a Jira dashboard or a Jira macro in Confluence. Teams such as our customer support teams have dashboards set up at well-known locations to monitor incidents in progress.

We fill in the following fields for every incident:

Jira field

Type

Help text

Summary

Text

What's the emergency?

Description

Text

What's the impact on customers? Include your contact details so responders can reach you

Severity

Single-select

(Hyperlink to a Confluence page with our severity scale on it) Choosing Sev 2 or 1 means you believe this must be resolved right now - people will be paged.

Faulty service

Single-select

The service that has the fault that's causing the incident. Take your best guess if unsure. Select "Unknown" if you have no idea.

Affected products

Checkboxes

Which products are affected by the incident? Select any that apply

Once the incident is created, its issue key is used in all internal communications about the incident.

Customers often open support cases about incidents that affect them. Once our customer support teams determine that these cases all relate to an incident, they label those cases with the incident's issue key in order to track the customer impact and to more easily follow up with affected customers when the incident is resolved.

### Raise a new incident

When the incident issue has been created but hasn't yet been assigned to an incident manager (IM), the incident is in a new state. This is the initial status in our Jira incident workflow.

We have a service that uses Jira webhooks to trigger a page alert when a new major incident is created. This alerts an on-call IM based on the service that was selected. For example, an incident with Bitbucket will page a Bitbucket incident manager. We also have a global catch-all roster of major incident managers known as "incident manager on call" or IMOC.

The page alert includes the incident's issue key, severity, and summary, which tells the incident manager where to go to start managing the incident (the Jira issue), what's generally wrong, and how severe it is.

### Open comms

The first thing the IM does when they come online is assign the incident issue to themselves, and progress the issue to the fixing state. The Jira issue assignee field also shows who the current IM is. In an emergency response, it's very important to be clear who's in charge, so we're pretty strict about making sure this field is accurate.

Next, the IM sets up the incident team's communication channels. The goal at this point is to establish and focus all incident team communications in well-known places. We normally use three team communication methods, each of which is represented by a field on the Jira issue, for every incident:

Chat room in Slack or another messaging service. This allows the team to communicate, share observations, links, and screenshots in a way that is timestamped and preserved. Giving the chat channel the same name as the issue key (for example, HOT-1234) makes it easier for people who need to be involved to join the conversation.

Video chat in a conferencing app like Skype, Blue Jeans or similar; or if you're all in the same place, gather the team in a physical room. We find that face-to-face communication helps teams work through things faster and with less back-and-forth.

A Confluence page called the "incident state document". When people simultaneously edit the same page, they can see what info is being gathered in real time. This is a great way to keep track of changes (for example, a table of who changed what, when, how, why, how to revert, etc), multiple streams of work, or an extended timeline. An incident state document is extremely useful as the source of truth during complex or extended incidents.

We've found that using both video chat and chat rooms works best during an incident, as both are optimized for different things. Video chat excels at creating a shared mental picture of the incident quickly through group discussion, while text chat is great for keeping a timestamped record of the incident, shared links to dashboards, screenshots, and other URLs.

These methods can also be used to record important observations, changes, and decisions that happen in unrecorded conversations. The IM or anyone on the incident team does this by simply noting observations, changes, and decisions in the dedicated chatroom as they happen in real-time. It's okay if it looks like people are talking to themselves! These notes are incredibly valuable during the postmortem when teams need to reconstruct the incident timeline and figure out the thing that caused it.

Most chat systems have a room topic feature. The IM updates the room topic with information about the incident and useful links, including:

The incident summary and severity.

Who is in what role, starting with the IM.

Links to the incident issue, the video chat room, and the incident state document.

This allows anyone with the incident's issue key to join the chat and come up to speed on the incident (remember that we named the chat channel based on the incident's issue key, for example, HOT-1234).

Finally, the IM sets their own personal chat status to the issue key of the incident they are managing. This lets their colleagues know that they're busy managing an incident.

---

## Incident Postmortems

## Incident postmortems

We practice blameless postmortems at Atlassian to ensure we understand and remediate the root cause of every incident with a severity of level 2 or higher. Here's a summarized version of our internal documentation describing how we run postmortems at Atlassian.

Use free incident post mortem template

### Get the handbook in print or PDF

We've got a limited supply of print versions of the Incident Management Handbook that we're shipping out for free. Or download a PDF version.

Get the handbook

### What is postmortem?

A postmortem is a written record of an incident that describes:

The incident's impact.

The actions taken to mitigate or resolve the incident.

The incident's root cause.

Follow-up actions taken to prevent the incident from happening again.

At Atlassian, we track all postmortems with Jira work items to ensure they are completed and approved. You may decide to use a simpler system, like a Confluence page for each postmortem, if your needs are less complex.

### Why do we do postmortems?

The goals of a postmortem are to understand all contributing root causes, document the incident for future reference and pattern discovery, and enact effective preventative actions to reduce the likelihood or impact of recurrence.

For postmortems to be effective at reducing repeat incidents, the review process has to incentivize teams to identify root causes and fix them. The exact method depends on your team culture; at Atlassian, we've found a combination of methods that work for our incident response teams:

Face-to-face meetings help drive appropriate analysis and align the team on what needs fixing.

Postmortem approvals by delivery and operations team managers incentivize teams to do them thoroughly.

Designated "priority actions" have an agreed Service Level Objective (SLO) which is either 4 or 8 weeks, depending on the service, with reminders and reports to ensure they are completed.

Attending to this process and making sure it is effective requires commitment at all levels in the organization. Our engineering directors and managers decided on the approvers and SLOs for action resolution in their areas. This system just encodes and tries to enforce their decisions.

### When is a postmortem needed?

We carry out postmortems for severity 1 and 2 incidents. Otherwise, they're optional.

During or shortly after resolving the issue, the postmortem owner creates a new postmortem issue.

### Who completes the postmortem?

The delivery team for the service that failed (the team that owns the "Faulty Service" on the incident issue) is responsible for completing the postmortem. That team selects the postmortem owner and assigns them the postmortem issue.

The postmortem owner drives the postmortem through drafting and approval, all the way until it's published. They are accountable for completion of the postmortem.

One or more postmortem approvers review and approve the postmortem, and are expected to prioritize follow-up actions in their backlog.

We have a Confluence page which lists the postmortem approvers (mandatory and optional) by service group, which generally corresponds to an Atlassian product (e.g. Bitbucket Cloud).

### How are postmortem actions tracked?

For every action that comes out of the postmortem, we:

Raise a Jira work item in the backlog of the team that owns it. All postmortem actions must be tracked in Jira.

Link them from the postmortem issue as "Priority Action" (for root cause fixes) or "Improvement Action" (for non-root-cause improvements).

We built some custom reporting using the Jira REST APIs to track how many incidents of each severity have not had their root causes fixed via the priority actions on the postmortem. The engineering managers for each department review this list regularly.

### Postmortem process

Running the postmortem process includes creating a postmortem issue, running a postmortem meeting, capturing actions, getting approval and (optionally) communicating the outcome.

The postmortem owner is responsible for running through these tasks:

Create a postmortem and link it to the incident.

Edit the postmortem issue, read the field descriptions and complete the fields.

To determine the root cause of the incident, use the "Five Whys" technique to traverse the causal chain until you find a good true root cause.

Schedule the postmortem meeting. Invite the delivery team, impacted teams and stakeholders, using the meeting invitation template.

Meet with the team and run through the meeting schedule below.

Follow up with the responsible dev managers to get the commitment to specific actions that will prevent this class of incident.

Raise a Jira work item for each action in the backlogs of the team(s) that own them. Link them from the postmortem issue as "Priority Action" (for root cause fixes) or "Improvement Action" (for other improvements).

Look up the appropriate approvers in Confluence and add them to the "Approvers" field on the postmortem.

Select the "Request Approval" transition to request approval from the nominated approvers. Automation will comment on the issue with instructions for approvers.

Follow up as needed until the postmortem is approved.

When the postmortem is approved, we have automation to create a draft postmortem blog in Confluence for you to edit and publish. Blogging postmortems share your hard-earned lessons, which multiplies their value.

Once the postmortem process is done, the actions are prioritized by the development team as part of their normal backlog according to the team's SLO.

### Postmortem meetings

We find that gathering the team to discuss learnings together results in deeper analysis into root causes. This is often over video conference due to our distributed teams, and sometimes done in groups where incidents involve large groups of people.

Our suggested agenda:

Remind the team that postmortems are blameless, and why

Confirm the timeline of events

Confirm the root causes

Generate actions using "open thinking" - "What could we do to prevent this class of incident in the future?"

Ask the team "What went well / What could have gone better / Where did we get lucky"

Suggested calendar booking template:

Please join me for a blameless postmortem of
, where we
.
