# [Microsoft] 微软敏捷研发仪式与系统可观测性规范 (Agile & Observability)

- **所属企业 / Company**: Microsoft Corporation
- **文档类别 / Category**: 研发规范与代码评审 (ENGINEERING)
- **访问权限 / Access Level**: ALL_EMPLOYEES
- **官方原文来源 / Official Source**: https://github.com/microsoft/code-with-engineering-playbook/tree/main/docs/agile-development
- **公开协议 / License**: MIT License (Microsoft Code With Engineering Playbook)
- **中文导览摘要**: 摘录自微软官方开源工程实践手册，包含敏捷开发核心仪式、远程异步协作清单、微服务日志/指标/链路可观测性设计及日志隐私保护规范。

---

## Agile Development Ceremonies

## Agile Ceremonies

## Sprint Planning

**Goals**

- The planning supports Diversity and Inclusion principles and provides equal opportunities.
- The Planning defines how the work is going to be completed in the sprint.
- Stories fit in a sprint and are designed and ready before the planning.

> **Note:** Self assignment by team members can give a feeling of fairness in how work is split in the team. Sometimes, this ends up not being the case as it can give an advantage to the loudest or more experienced voices in the team. Individuals also tend to stay in their comfort zone, which might not be the right approach for their own growth.*

> Working with AI tools note: Some teams adapt sprint planning cadence to support the faster patterns which AI tools bring — favoring short, lightweight planning events or a continuous planning cadence when this enables faster feedback and delivery. Use AI-assisted planning tools (e.g., Copilot or planning assistants) to draft plans or acceptance criteria, but always validate and adapt output collaboratively with the team.

### Sprint Goal

Consider defining a sprint goal, or list of goals for each sprint. Effective sprint goals are a concise bullet point list of items. A Sprint goal can be created first and used as an input to choose the Stories for the sprint. A sprint goal could also be created from the list of stories that were picked for the Sprint.

The sprint goal can be used:

- At the end of each stand up meeting, to remember the north star for the Sprint and help everyone taking a step back
- During the sprint review ("was the goal achieved?", "If not, why?")

> **Note:** A simple way to define a sprint goal, is to create a User Story in each sprint backlog and name it "Sprint XX goal". You can add the bullet points in the description.*

### Stories

Example 1: Preparing in advance

- The dev lead and product owner plan time to prepare the sprint backlog ahead of sprint planning.
- The dev lead uses their experience (past and on the current project) and the estimation made for these stories to gauge how many should be in the sprint.
- The dev lead asks the entire team to look at the tentative sprint backlog in advance of the sprint planning.
- The dev lead assigns stories to specific developers after confirming with them that it makes sense
- During the sprint planning meeting, the team reviews the sprint goal and the stories. Everyone confirms they understand the plan and feel it's reasonable.

Example 2: Building during the planning meeting

- The product owner ensures that the highest priority items of the product backlog is refined and estimated following the team estimation process.
- During the Sprint planning meeting, the product owner describe each stories, one by one, starting by highest priority.
- For each story, the dev lead and the team confirm they understand what needs to be done and add the story to the sprint backlog.
- The team keeps considering more stories up to a point where they agree the sprint backlog is full. This should be informed by the estimation, past developer experience and past experience in this specific project.
- Stories are assigned during the planning meeting:
  - **Option 1:** The dev lead makes suggestion on who could work on each stories. Each engineer agrees or discuss if required.
  - **Option 2:** The team review each story and engineer volunteer select the one they want to be assigned to.
  > **Note**: this option might cause issues with the first core expectations. Who gets to work on what? Ultimately, it is the dev lead responsibility to ensure each engineer gets the opportunity to work on what makes sense for their growth.)

### Tasks

Examples of approaches for task creation and assignment:

- Stories are split into tasks ahead of time by dev lead and assigned before/during sprint planning to engineers.
- Stories are assigned to more senior engineers who are responsible for splitting into tasks.
- Stories are split into tasks during the Sprint planning meeting by the entire team.

> **Note**: Depending on the seniority of the team, consider splitting into tasks before sprint planning. This can help getting out of sprint planning with all work assigned. It also increase clarity for junior engineers.

### Sprint Planning Resources

- Definition of Ready
- [Sprint Goal Template](https://www.scrum.org/resources/blog/five-questions-sprint-goal)
- [Planning](https://scrumguides.org/scrum-guide.html#sprint-planning 'Sprint Planning')
- [Refinement](https://learn.microsoft.com/devops/plan/what-is-agile-development#diligent-backlog-refinement 'Refinement')
- [User Stories Applied: For Software Development](https://www.goodreads.com/book/show/3856.User_Stories_Applied)

## Estimation

**Goals**

- Estimation supports the predictability of the team work and delivery.
- Estimation re-enforces the value of accountability to the team.
- The estimation process is improved over time and discussed on a regular basis.
- Estimation is inclusive of the different individuals in the team.

Rough estimation is usually done using a representative mid-level engineer (for example, a typical mid-level developer) or based on team historical velocity.

### Example 1: T-shirt Sizes

- The team use t-shirt sizes (S, M, L, XL) and agrees in advance which size fits a sprint. In this example: S, M fits a sprint, L, XL too big for a sprint and need to be split / refined
- The dev lead with support of the team roughly estimates how much S and M stories can be done in the first sprints
- This rough estimation is refined over time and used to as an input for future sprint planning and to adjust project end date forecasting

### Example 2: Single Indicator

- The team uses a single indicator: "does this story fits in one sprint?", if not, the story needs to be split
- The dev lead with support of the team roughly estimates how many stories can be done in the first sprints
- How many stories are done in each sprint on average is used as an input for future sprint planning and as an indicator to adjust project end date forecasting

### Example 3: Planning Poker

- The team does planning poker and estimates in story points
- Story points are roughly used to estimate how much can be done in next sprint
- The dev lead and the Technical Program Manager (TPM) use past sprints and observed velocity to adjust project end date forecasting

### Other Considerations

- Estimating stories using story points in smaller project does not always provide the value it would in bigger ones.
- Avoid converting story points or t-shirt sizes to days.

#### Measure Estimation Accuracy

- Collect data to monitor estimation accuracy and sprint completion over time to drive improvements.
- Use the sprint goal to understand if the estimation was correct. If the sprint goal is met: does anything else matter?

#### Scrum Practices

While Scrum does not prescribe how to size work, Professional Scrum is biased away from absolute estimation (hours, function points, ideal-days, etc.) and towards relative sizing.

**Planning Poker**

Planning Poker is a collaborative technique to assign relative size. Developers may choose whatever units they want - story points and t-shirt sizes are examples of units.

**'Same-Size' Product Backlog Items (PBIs)**

'Same-Size' PBIs is a relative estimation approach that involves breaking items down small enough that they are roughly the same size. Velocity can be understood as a count of PBIs; this is sometimes used by teams doing continuously delivery.

**'Right-Size' Product Backlog Items (PBIs)**

'Right-Size' PBIs is a relative estimation approach that involves breaking things down small enough to deliver value in a certain time period (i.e. get to Done by the end of a Sprint). This is sometimes associated with teams utilizing flow for forecasting. Teams use historical data to determine if they think they can get the PBI done within the confidence level that their historical data says they typically get a PBI done.

### Estimation Resources

- [The Most Important Thing You Are Missing about Estimation](https://www.scrum.org/resources/blog/most-important-thing-you-are-missing-about-estimation)

## Retrospectives

**Goals**

- Retrospectives lead to actionable items that help grow the team's engineering practices. These items are in the backlog, assigned, and prioritized to be fixed by a date agreed upon (default being next retrospective).
- Retrospectives are used to ask the hard questions ("we usually don't finish what we plan, let's talk about this") when necessary.

**Suggestions**

- Consider [other retro formats](https://www.goodreads.com/book/show/721338.Agile_Retrospectives) available outside of Mad Sad Glad.
  - **Gather Data:** Triple Nickels, Timeline, Mad Sad Glad, Team Radar
  - **Generate Insights:** 5 Whys, Fishbone, Patterns and Shifts
- Consider setting a retro focus area.
- Schedule enough time to ensure that you can have the conversation you need to get the correct plan an action and improve how you work.
- Bring in a neutral facilitator for project retros or retros that introspect after a difficult period.

Use the following retrospectives techniques to address specific trends that might be emerging on an engagement

### 5 Whys

If a team is confronting a problem and is unsure of the exact root cause, the 5 whys exercise taken from the business analysis sector can help get to the bottom of it. For example, if a team cannot get to *Done* each Sprint, that would go at the top of the whiteboard. The team then asks why that problem exists, writing that answer in the box below.  Next, the team asks why again, but this time in response to the *why* they just identified. Continue this process until the team identifies an actual root cause, which usually becomes apparent within five steps.

### Processes, Tools, Individuals, Interactions and the Definition of Done

This approach encourages team members to think more broadly.  Ask team members to identify what is going well and ideas for improvement within the categories of processes, tools, individuals/interactions, and the Definition of Done.  Then, ask team members to vote on which improvement ideas to focus on during the upcoming Sprint.

### Focus

This retrospective technique incorporates the concept of visioning. Using this technique, you ask team members where they would like to go?  Decide what the team should look like in 4 weeks, and then ask what is holding them back from that and how they can resolve the impediment.  If you are focusing on specific improvements, you can use this technique for one or two Retrospectives in a row so that the team can see progress over time.

### Retrospective Resources

- [Agile Retrospective: Making Good Teams Great](https://www.goodreads.com/book/show/721338.Agile_Retrospectives)
- [Retrospective](https://scrumguides.org/scrum-guide.html#sprint-retrospective 'Retrospective')

## Sprint Demo

**Goals**

- Each sprint ends with demos that illustrate the sprint goal and how it fits in the engagement goal.

**Suggestions**

- Consider not pre-recording sprint demos in advance. You can record the demo meeting and archive them.
- A demo does not have to be about running code. It can be showing documentation that was written.

### Sprint Demo Resources

- [Sprint Review/Demo](https://scrumguides.org/scrum-guide.html#sprint-review 'Sprint Review')

## Stand-Up

**Goals**

- The stand-up is run efficiently.
- The stand-up helps the team understand what was done, what will be done and what are the blockers.
- The stand-up helps the team understand if they will meet the sprint goal or not.

**Suggestions**

- Keep stand up short and efficient. Table the longer conversations for a parking lot section, or for a conversation that will be planned later.
- Run daily stand ups: 15 minutes of stand up and 15 minutes of parking lot.
- If someone cannot make the stand-up exceptionally: Ask them to do a written stand up in advance.
- Stand ups should include everyone involved in the project, including the customer.
- Projects with widely divergent time zones should be avoided if possible, but if you are on one, you should adapt the standups to meet the needs and time constraints of all team members.

### Stand-Up Resources

- [Stand-Up/Daily Scrum](https://scrumguides.org/scrum-guide.html#daily-scrum 'Stand-up/Daily Scrum')

---

## Logs vs. Metrics vs. Traces

## Logs vs Metrics vs Traces

## Overview

### Metrics

The purpose of metrics is to inform observers about the health & operations regarding a component or system. A metric represents a point in time measurement of a particular source, and data-wise it tends to be very small. The compact size allows for efficient collection even at scale in large systems. Metrics also lend themselves very well to pre-aggregation within the component before collection, reducing computation cost for processing & storing large numbers of metric time series in a central system. Due to how efficiently metrics are processed & stored, it lends itself very well for use in automated alerting, as metrics are an excellent source for the health data for all components in the system.

### Logs

Log data inform observers about the discrete events that occurred within a component or a set of components. Just about every software component logs information about its activities over time. This rich data tends to be much larger than metric data and can cause processing issues, especially if components are logging too verbosely. Therefore, using log data to understand the health of an extensive system tends to be avoided and depends on metrics for that data. Once metric telemetry highlights potential problem sources, filtered log data for those sources can be used to understand what occurred.

### Traces

Whereas logging provides an overview to a discrete, event-triggered log, tracing encompasses a much wider, continuous view of an application. The goal of tracing is to following a program’s flow and data progression.

In many instances, tracing represents a single user’s journey through an entire app stack. Its purpose isn’t reactive, but is instead focused on optimization. By tracing through a stack, developers can identify bottlenecks and focus on improving performance.

A distributed trace is defined as a collection of spans. A span is the smallest unit in a trace and represents a piece of the workflow in a distributed landscape. It can be an HTTP request, call to a database, or execution of a message from a queue.

When a problem does occur, tracing allows you to see how you got there:

* Which function.
* The function’s duration.
* Parameters passed.
* How deep into the function the user could get.

## Usage Guidance

When to use metric or log data to track a particular piece of telemetry can be summarized with the following points:

* Use metrics to track the occurrence of an event, counting of items, the time taken to perform an action or to report the current value of a resource (CPU, memory, etc.)
* Use logs to track detailed information about an event also monitored by a metric, particularly errors, warnings or other exceptional situations.
* A trace provides visibility into how a request is processed across multiple services in a microservices environment. Every trace needs to have a unique identifier associated with it.

---

## Privacy in Logs

## Guidance for Privacy

## Overview

To ensure the privacy of your system users, as well as comply with several regulations like GDPR, some types of data shouldn’t exist in logs.
This includes customer's sensitive, Personal Identifiable Information (PII), and any other data that wasn't legally sanctioned.

### Recommended Practices

1. Separate components and minimize the parts of the system that log sensitive data.
2. Keep sensitive data out of URLs, since request URLs are typically logged by proxies and web servers.
3. Avoid using PII data for system debugging as much as possible. For example, use ids instead of usernames.
4. Use Structured Logging and include a deny-list for sensitive properties.
5. Put an extra effort on spotting logging statements with sensitive data during code review, as it is common for reviewers to skip reading logging statements. This can be added as an additional checkbox if you're using Pull Request Templates.
6. Include mechanisms to detect sensitive data in logs, on your organizational pipelines for QA or Automated Testing.

### Tools and Implementation Methods

Use these tools and methods for sensitive data de-identification in logs.

#### Application Insights

Application Insights offers telemetry interception in some of the SDKs, that can be done by implementing the `ITelemetryProcessor` interface.
ITelemetryProcessor processes the telemetry information before it is sent to Application Insights, and can be useful in many situations, such as filtering and modifications. Below is an example of intercepting 'trace' typed telemetry:

```csharp
using Microsoft.ApplicationInsights.DataContracts;

namespace Example
{
    using Microsoft.ApplicationInsights.Channel;
    using Microsoft.ApplicationInsights.Extensibility;

    internal class RedactTelemetryInitializer : ITelemetryInitializer
    {
        public void Initialize(ITelemetry telemetry)
        {
            var requestTelemetry = telemetry as TraceTelemetry;
            if (requestTelemetry == null) return;
            # redact emails from the message parameter
            requestTelemetry.Message = Regex.Replace(requestTelemetry.Message, @"[^@\s]+@[^@\s]+\.[^@\s]+", "[email removed]");
        }
    }
}
```

#### Elastic Stack

Elastic Stack (formerly "ELK stack") allows logs interception by Logstash's [filter-plugins](https://www.elastic.co/guide/en/logstash/current/filter-plugins.html).
Using some of the existing plugins, like 'mutate', 'alter' and 'prune' might be sufficient for most cases of deidentifying and redacting PIIs.
For a more robust and customized use-case, a 'ruby' plugin can be used, executing arbitrary Ruby code.
Filter plugins also exists in some Logstash alternatives, like [Fluentd](https://docs.fluentd.org/filter) and [Fluent Bit](https://docs.fluentbit.io/manual/pipeline/filters).

#### Presidio

[Presidio](https://github.com/microsoft/presidio) offers data protection and anonymization API. It provides fast identification and anonymization modules for private entities in text.
Presidio allows using predefined or custom PII recognizers, leveraging Named Entity Recognition, regular expressions, rule based logic and checksum with relevant context in multiple languages.
It can be used alongside the log interception methods mentioned above to help and ensure sensitive data is properly managed and governed.
Presidio is containerized for REST HTTP API and also can be installed as a python package, to be called from python code.
Instead of handling the anonymization in the application code, both APIs can be used using external calls.
Elastic Stack, for example, can handle PII redaction using the 'ruby' filter plugin to call Presidio in REST HTTP API, or by calling a python script consuming Presidio as a package:

`logstash.conf`

```ruby
input {
    ...
}

filter {
   ruby {
    code => 'require "open3"
             message = event.get("message")
             # Call a python script triggering Presidio analyzer and anonymizer, and printing the result.
             cmd =  "python /path/to/presidio/anonymization/script.py \"#{message}\""
             # Fetch the script's stdout
             stdin, stdout, stderr = Open3.popen3(cmd)
             # Override message with the anonymized text.
             event.set("message", stdout.read)
             filter_matched(event)'
   }
}

output {
    ...
}
```
