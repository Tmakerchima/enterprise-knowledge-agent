# [GitHub] 安全应急响应团队（SIRT）与漏洞协同披露政策 (Security & SIRT RFC-2350)

- **所属企业 / Company**: GitHub Inc.
- **文档类别 / Category**: 信息安全与权限管理 (SECURITY)
- **访问权限 / Access Level**: ALL_EMPLOYEES
- **官方原文来源 / Official Source**: https://github.com/github/docs/tree/main/content/site-policy/security-policies
- **公开协议 / License**: CC BY 4.0 (GitHub Official Site Policies)
- **中文导览摘要**: 摘录自 GitHub 官方公开安全政策库，详述安全事件响应团队（SIRT RFC-2350）职能、安全漏洞协同披露流程、恶意代码零容忍政策及账户申诉恢复机制。

---

## GitHub Security Incident Response Team (SIRT RFC-2350)

## 1. Document Information

TLP:CLEAR

### 1.1 Date of Last Update

Version 1.02, updated 2025-12-18.

### 1.2 Distribution List for Notifications

There is no distribution list for changes to this document.

### 1.3 Locations where this Document May Be Found

The current version of this document may be found at:

https://docs.github.com/site-policy/security-policies/github-sirt-description-rfc-2350

## 2. Contact Information

### 2.1 Name of the Team

GitHub Security Incident Response Team (SIRT)

Subteams:

* Corporate Security Incident Response Team (CSIRT)
* Product Security Incident Response Team (PSIRT)
* Bug Bounty

### 2.2 Address

GitHub SIRT
88 Colin P. Kelly Jr. St.
San Francisco, CA 94107
United States

### 2.3 Time Zone

Our team mainly works in the contiguous United States and keeps to these hours:

* EST/EDT
* CST/CDT
* MST/MDT
* PST/PDT

### 2.4 Telephone Number

None available.

### 2.5 Facsimile Number

None available.

### 2.6 Other Telecommunication

None available.

### 2.7 Electronic Mail Address

security(at)github(dot)com

This relays email to the human(s) on duty for GitHub SIRT.

### 2.8 Public Keys and Encryption Information

GitHub SIRT has a PGP public key:

* Key ID: `B0614CADF0EAF85433C715A508F419AA6FB92A90`
* Key expiry: `2027-12-18`

```text
-----BEGIN PGP PUBLIC KEY BLOCK-----

mDMEaURZwxYJKwYBBAHaRw8BAQdAg7ZWj5TyaA/C590af0ldWITh7zd8Z17NYH0f
7FGKcLe0JUdpdEh1YiBTZWN1cml0eSA8c2VjdXJpdHlAZ2l0aHViLmNvbT6ImQQT
FgoAQRYhBLBhTK3w6vhUM8cVpQj0GapvuSqQBQJpRFnDAhsDBQkDwmcABQsJCAcC
AiICBhUKCQgLAgQWAgMBAh4HAheAAAoJEAj0GapvuSqQlLkBANp/JNGXDOIkQL8J
Fwmhr+ITQ1gudJtf29GS8h05jm9iAQCoEiDUQLgngX/qxjT0OEdTXjYk39JGItNE
klI0rrZzCLg4BGlEWcMSCisGAQQBl1UBBQEBB0A+yeNKyL9TqzHVzo4yksCfOiDo
Y7bbI9gr1a/LAIRaKQMBCAeIfgQYFgoAJhYhBLBhTK3w6vhUM8cVpQj0GapvuSqQ
BQJpRFnDAhsMBQkDwmcAAAoJEAj0GapvuSqQnOMA/ik/dvObq/da3zEbRt90Z10p
A5CG9QOixXSNJ7Jj6DIlAQChy/9nM6olIwmoBl8x0FtZoqzYxFcocLxFElJfk0tk
Cw==
=yWk0
-----END PGP PUBLIC KEY BLOCK-----
```

### 2.9 Team Members

The list of team members is not publicly available.

### 2.10 Other Information

None available.

### 2.11 Points of Customer Contact

Vulnerabilities should be reported to our bug bounty program:

https://bounty.github.com

GitHub customers should contact their account manager or GitHub Support for first level support and escalations:

https://support.github.com

Other security related communications can be directed to our email address detailed in Section 2.7.

## 3. Charter

### 3.1 Mission Statement

GitHub is committed to maintaining the confidentiality, integrity, and availability of both its platform and the intellectual property and personal information of its users, customers, and employees. In order to ensure these principles are upheld, GitHub maintains robust vulnerability management, incident response, and threat hunting capabilities.

### 3.2 Constituency

Our constituency is any individual or organization that uses a GitHub product or service, as well as GitHub employees, contractors, and GitHub Inc.

Some examples of GitHub products and services are:

* GitHub.com
* GitHub Enterprise Server
* GitHub Actions
* GitHub Desktop
* GitHub CLI
* GitHub API
* npm

### 3.3 Sponsorship and/or Affiliation

GitHub SIRT is a team within GitHub. Funding is provided by GitHub.

### 3.4 Authority

GitHub SIRT operates under the authority of the Chief Information Security Officer of GitHub.

## 4. Policies

### 4.1 Types of Incidents and Level of Support

GitHub SIRT is authorized to address all types of computer security incidents which occur, or threaten to occur, within its constituency.

The level of support depends on the type and severity of the given security incident, the number of affected entities within our constituency, and our resources at the time.

### 4.2 Co-operation, Interaction and Disclosure of Information

GitHub SIRT takes every effort to safely and securely share information with affected parties during incident response situations while respecting the privacy and trust of our constituents.

### 4.3 Communication and Authentication

GitHub SIRT makes use of the Traffic Light Protocol (TLP) for information sharing.

Email is the preferred method of communication. All sensitive information should be encrypted using the GitHub SIRT PGP key (as detailed in Section 2.8) prior to sending.

## 5. Services

### 5.1 Incident Response

GitHub SIRT is responsible for incident response internally at GitHub where at least one member of the constituency is affected.

GitHub SIRT does not provide incident response services for customers. Every effort is made to provide timely and accurate information during security incidents to affected customers so they can conduct their own investigations and respond appropriately. See section 2.11 for customer points of contact.

#### 5.1.1 Incident Triage

GitHub SIRT carries out the following activities for incident triage:

* Security signals are collected and interpreted to determine risk, severity, and priority.
* Investigation as to whether an incident occurred and what its effect and impact was.

This list is not exhaustive.

#### 5.1.2 Incident Coordination

GitHub SIRT carries out the following activities for incident coordination:

* Situational awareness and analysis for stakeholders such as engineering, legal, and support teams.
* Command role with authority to direct resources as required.
* External coordination with affected or involved third-parties.

This list is not exhaustive.

#### 5.1.3 Incident Resolution

GitHub SIRT carries out the following activities for incident resolution:

* Engages relevant internal teams to eradicate, restore, and secure.
* Collection and storage of evidence for internal use as well as potential law enforcement involvement.
* Notification to affected constituents.
* Postmortem authoring with lessons learned and post-incident repair items.

This list is not exhaustive.

### 5.2 Proactive Activities

GitHub SIRT develops, maintains, and operates threat hunting and detection tools and techniques to proactively identify risks and threats.

Work is also done on education, preparation, workflow development, and community outreach.

## 6. Incident Reporting Forms

None available. Please review Section 2.11 for reporting guidance.

## 7. Disclaimers

While every precaution will be taken in the preparation of information, notifications and alerts, GitHub SIRT assumes no responsibility for errors or omissions, or for damages resulting from the use of the information contained within.

---

## Coordinated Disclosure of Security Vulnerabilities

We want to keep GitHub safe for everyone. If you've discovered a security vulnerability in GitHub, we appreciate your help in disclosing it to us in a coordinated manner.

## Bounty Program

Like several other large software companies, GitHub provides a bug bounty to better engage with security researchers. The idea is simple: hackers and security researchers (like you) find and report vulnerabilities through our coordinated disclosure process. Then, to recognize the significant effort that these researchers often put forth when hunting down bugs, we reward them with some cold hard cash.

Check out the [GitHub Bug Bounty](https://bounty.github.com) site for bounty details, review our comprehensive Legal Safe Harbor Policy terms as well, and happy hunting!

---

## Active Malware or Exploits Policy

Being part of a community includes not taking advantage of other members of the community. We do not allow anyone to use our platform in direct support of unlawful attacks that cause technical harms, such as using GitHub as a means to deliver malicious executables or as attack infrastructure, for example by organizing denial of service attacks or managing command and control servers. Technical harms means overconsumption of resources, physical damage, downtime, denial of service, or data loss, with no implicit or explicit dual-use purpose prior to the abuse occurring.

  Note that GitHub allows dual-use content and supports the posting of content that is used for research into vulnerabilities, malware, or exploits, as the publication and distribution of such content has educational value and provides a net benefit to the security community. We assume positive intention and use of these projects to promote and drive improvements across the ecosystem.

  In rare cases of very widespread abuse of dual-use content, we may restrict access to that specific instance of the content to disrupt an ongoing unlawful attack or malware campaign that is leveraging the GitHub platform as an exploit or malware CDN. In most of these instances, restriction takes the form of putting the content behind authentication, but may, as an option of last resort, involve disabling access or full removal where this is not possible (e.g. when posted as a gist). We will also contact the project owners about restrictions put in place where possible.

  Restrictions are temporary where feasible, and do not serve the purpose of purging or restricting any specific dual-use content, or copies of that content, from the platform in perpetuity. While we aim to make these rare cases of restriction a collaborative process with project owners, if you do feel your content was unduly restricted, we have an appeals process in place.

  To facilitate a path to abuse resolution with project maintainers themselves, prior to escalation to GitHub abuse reports, we recommend, but do not require, that repository owners take the following steps when posting potentially harmful security research content:

* Clearly identify and describe any potentially harmful content in a disclaimer in the project’s README.md file or source code comments.
* Provide a preferred contact method for any 3rd party abuse inquiries through a SECURITY.md file in the repository (e.g. "Please create an issue on this repository for any questions or concerns"). Such a contact method allows 3rd parties to reach out to project maintainers directly and potentially resolve concerns without the need to file abuse reports.

  _GitHub considers the npm registry to be a platform used primarily for installation and run-time use of code, and not for research._

---

## Appeal and Reinstatement Process

## Appeal and Reinstatement

While the majority of interactions between individuals in the GitHub and npm communities fall within our Acceptable Use Policies, Community Guidelines, and Open-Source Terms, violations of those policies do occur at times. When they do, GitHub staff may need to take enforcement action to address the violations. However, we understand that sometimes we might make mistakes. In some cases there may be a basis to reverse a moderation action taken (or not taken) by GitHub Staff. To ensure our policies and outcomes are applied evenly, GitHub provides an internal complaint-handling process where users can submit requests for reinstatement or provide additional information to appeal a moderation decision.

## What are Appeals and Reinstatements?

Both Appeals and Reinstatements may arise in relation to decisions to block content from being published or to disable or limit access to content or an account, including decisions whether or not to:

* Remove, disable access to, or restrict visibility of content
* Suspend or terminate access to an account
* Suspend or terminate access to the service, in whole or in part
* Suspend, terminate or otherwise restrict the ability to monetize content
* Block publishing of content on npm

A “Reinstatement” is where a user wishes to regain access to their account or content and is willing to make any necessary changes to address the violation and agrees not to violate our terms going forward.

An “Appeal” is where a user disputes that a violation has occurred and can provide additional information to show that a different decision should have been reached.

## How this works

If you'd like to seek Reinstatement or wish to Appeal an enforcement action on GitHub or npm, please fill out the applicable form:
* [GitHub Appeal and Reinstatement form](https://support.github.com/contact/reinstatement)
* [npm Appeal and Reinstatement form](https://support.github.com/support/contact/product-selection/reinstatement-requests/npm-reinstatement-request)

If you are unable to sign in to your GitHub account, see [Unable to sign in](https://support.github.com/contact/cannot_sign_in) to contact GitHub Support. After you verify your email, you can access the appeal and reinstatement forms.

On GitHub, you may seek Reinstatement or Appeal a moderation decision for up to six months following the decision. GitHub may, in its discretion, refuse to consider any requests submitted more than six months after the decision.

GitHub staff will review the information provided in the form to determine whether there is sufficient information to warrant Reinstatement or granting of an Appeal.

### Reinstatements

Where a user can agree to abide by our Acceptable Use Policies moving forward and has made the changes necessary to address the violation(s), we may choose to reinstate their account or content depending on the circumstances and severity of the initial violation.

All legitimate Reinstatement requests will be reviewed initially by GitHub staff and will be answered with a decision.

### Appeals

Where a user seeks to dispute a decision, they can use the form to explain their basis for disputing the decision and to provide any additional information regarding the alleged violation that they believe should have led to a different decision.

If the information provided demonstrates that a different conclusion should have been reached, we may be able to grant an Appeal. GitHub will reverse or modify its decision when the Appeal contains sufficient grounds for us to determine that (i) our decision to act or not to act was mistaken; (ii) that the content or conduct was not illegal and not incompatible with our Terms; or (iii) that the content or conduct warrants a lesser severity of action than the measure taken.

All decisions on Appeal are made by humans and not by any automated means. If the GitHub Staff reviewer on the Appeal is the same person who made the initial determination and that staff member believes their initial conclusion was correct (and thus would be inclined to deny the Appeal), a different member of GitHub’s staff will independently review the Appeal.

All legitimate Appeals will be answered with a final decision.

## Transparency

We track Appeals and Reinstatements in our [Transparency Center](https://transparencycenter.github.com/appeals/).

### Legal Rights

If you believe that a final decision made on Appeal is still incorrect you may, in certain circumstances, have additional rights to seek review of the decision under your local law. For example, if you are located in the European Union, it might be possible to access an out-of-court dispute settlement process under the [Digital Services Act](https://eur-lex.europa.eu/eli/reg/2022/2065/oj#d1e2819-1-1). This process reflects GitHub's commitment to internationally recognized human rights set out in the United Nations Guiding Principles on Business and Human Rights (UNGPs), privacy, and free expression.
