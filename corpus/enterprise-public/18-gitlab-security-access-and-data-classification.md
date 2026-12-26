# [GitLab] 信息安全、访问权限与数据分级标准 (Security & Access Control)

- **所属企业 / Company**: GitLab Inc.
- **文档类别 / Category**: 信息安全与权限管理 (SECURITY)
- **访问权限 / Access Level**: ADMIN_ONLY
- **官方原文来源 / Official Source**: https://handbook.gitlab.com/handbook/security/security-and-technology-policies/access-management-policy/
- **公开协议 / License**: CC BY-SA 4.0 (GitLab Public Handbook)
- **中文导览摘要**: 摘录自 GitLab 信息安全治理手册（限管理员检索），规定最小权限访问控制、账号生命周期审计、企业数据安全分级（Red/Orange/Yellow/Green）及密码安全标准。

---

## Access Management Policy

## Purpose

This policy is intended to outline the access management controls implemented by GitLab.

## Scope

These controls apply to information and information processing systems at the application and operating system layers, including networks and network services.

## Roles & Responsibilities

| Role | Responsibility |
| --- | --- |
| Security Assurance | Responsible for the continuous monitoring of adherence to this policy |
| Business or Technical System Owners AND All Team Members | Responsible for adherence to this policy and related standards |
| Security Assurance Management (Code Owners) | Responsible for approving significant changes and exceptions to this policy |

## Policy

### Access requests and reviews

Access requests are opened for all new or changing access.

Access requests are approved prior to making access changes.

Access requests and reviews are documented.

An exception process exists for access requests.

### Access revocation

Access is deprovisioned upon cessation of employment.

### Job transfers

Access is deprovisioned or provisioned upon job transfer, as appropriate for the transfer.

### Access reviews

Access reviews are performed to confirm existing access.

### Access Management Standard

For further details on GitLab's access management processes, please review the [Access Management Standard](https://internal.gitlab.com/handbook/security/access-management-standard/) in the Internal Handbook.

## Exceptions

Exceptions to this policy will be tracked as per the Security and Technology Policy Exception Management Process.

---

## Data Classification Standard

## Purpose

The Data Classification Standard defines data type and categories and provides the associated Data Classification of each for the purposes of determining the level of protection to be applied to GitLab and Customer's Data throughout its lifecycle.

## Scope

The Data Classification Standard applies to all GitLab team members, contractors, consultants, vendors and other service providers that handle, manage, store or transmit GitLab data.

## Roles &amp; Responsibilities

| Role  | Responsibility |
|-----------|-----------|
| GitLab Team Members | Responsible for adhering to the requirements outlined in this standard |
| Data Owners | Responsible for approving exceptions to this standard for their owned data types. These are generally the Business Owners of a system. |
| Security and Legal (Code Owners) | Responsible for approving significant changes and exceptions to this standard |

### GitLab Responsibilities

- GitLab team members, contractors, consultants, vendors and all other service providers acting on behalf of GitLab are required to review and understand this data classification standard, and how to handle data according to the classification levels below unless otherwise noted.

- Data Owners shall determine the classification of data in accordance with this standard. The Data Classification Index (internal only) provides a list of various types of data and their classification level. If you cannot identify the data element or are uncertain of the risk associated with the data and how it should be classified and handled, please contact the Security Risk team in Slack via @security-risk.

- To maintain our culture of security, transparency and to minimize the risk to our sensitive data and our customers, GitLab team members are required to complete Data Classification Training as part of GitLab's Security Awareness Training to help understand the different types of data at GitLab and how to keep it SAFE. Training is available via [LevelUp](https://levelup.edcast.com/), GitLab's internal learning platform.

### Customer Responsibilities

- GitLab customers are responsible for managing their own data, to include identification and classification according to their own internal requirements. GitLab handles our Customer's Data internally according to our non-disclosure obligations written in our Mutual Non Disclosure Agreement and the classifications identified in this standard.

## Standard

### Data Classification Definitions

- Personal Data: Any data, individually or when combined with other data, that identifies, relates to, describes or is reasonably capable of being associated with or linked to an identifiable natural person (a 'data subject'), whether directly or indirectly.

- Customer's Data: Refers to the electronic data, originating from the GitLab platform and supporting infrastructure, that was uploaded/created/generated by GitLab customers and processed in the GitLab application with a label of Private, Confidential, or Internal by the customer and subject to legal or contractual obligations. Note that Customer's Data (RED Data) does not include data elements about the customer such as contact or billing information (Orange Data).

- Regulated Data: Data subject to specific regulatory frameworks requiring enhanced security controls and compliance measures beyond standard data protection requirements.

Regardless of whether customer uploaded/created/generated data exists within private (e.g., projects, groups, sub-groups, and profiles), confidential (e.g., issues and epics), or internal (e.g., comments/notes) GitLab objects, it should not be shared with third parties unless they are an [approved sub-processor](https://about.gitlab.com/privacy/subprocessors/), they are sharing data for required legal compliance purposes, or a separate legal approval has been obtained.

### Data Classification Levels

Examples of each data type: [See Data Classification Index](https://internal.gitlab.com/handbook/security/policies_and_standards/standards/data_classification/) (internal only)

#### RED{.text-danger #red}

Restricted and must remain confidential. This is GitLab's most sensitive data and access to it should be considered privileged and must be explicitly approved. Exposure of this data to unauthorized parties could cause extreme loss to GitLab and/or its customers. In the gravest scenario, exposure of this data could trigger or cause a business extinction event.

Examples include:

- Customer's Data (see definition above in the Data Classification Definitions section)

#### REGULATED RED
{style="color: #8B0000" #regulated}

Data subject to specific regulatory frameworks requiring enhanced security controls and compliance measures. Some Red Data is Regulated and needs to be treated differently than other Red Data. Access to this data requires explicit approval and must comply with applicable regulatory requirements. Exposure of this data to unauthorized parties could cause significant loss to GitLab and/or its customers, trigger regulatory violations, and potentially result in loss of certifications, authorizations, or legal penalties.

Regulated Data is organized into subcategories based on the applicable regulatory framework:

#### REGULATED-CUI

Controlled Unclassified Information as defined by NIST SP 800-171 and other U.S. government regulations

- Data marked or identified as CUI by customers or partners and intended for NIST SP 800-171-compliant environments
- Information requiring safeguarding under various U.S. laws, regulations, or government policies
- Must comply with NIST SP 800-171 security controls and requirements

#### REGULATED-FEDRAMP

Data requiring FedRAMP Moderate or High security controls for federal cloud services

- Customer data explicitly designated for FedRAMP-authorized environments (e.g. GitLab Dedicated for Government in AWS GovCloud)
- Data requiring compliance with FedRAMP security control baselines
- Information systems processing federal data under FedRAMP authorizations

Red Data including Regulated Data may not be transmitted from an approved Red data source to any other systems or solutions without first obtaining approval from the Privacy and Security teams.  Any Vendors that process Red Data must first undergo a factual and legal analysis that justifies their processing in accordance with our Customer agreements, as well as global privacy and data security laws. For any questions or concerns related to the transmission of Red data between systems, please reach out to # security_help.

#### ORANGE
{style="color: #fd7e14" #orange}

Data subject to laws and regulation that should not be made generally available. Unauthorized access or disclosure could cause significant or financial material loss, risk of harm to GitLab if exposed to unauthorized parties, break contractual obligations, and/or adversely impact GitLab, its partners, employees, contractors, and customers.

Examples include:

- Personal Data
  - Any vendor who is in possession of any form of Personal Data must have appropriate contractual terms that address GitLab data protection requirements (e.g. a Data Processing Agreement).
  - If Personal Data comprises a part of the data set to be processed, then the data classification for that data set should be Orange and the classification cannot be Yellow or Green, even if the majority of the data set is Yellow or Green data.
  - The source of the Personal Data should not change its classification to a level below Orange since Personal data gathered from public sources is not exempt from protection under certain data protection laws.
  - If you have doubts as to whether something is Personal Data, please see an exhaustive list of Personal Data elements in the [Data Classification Index](https://internal.gitlab.com/handbook/security/policies_and_standards/standards/data_classification/) (internal only)
- GitLab Intellectual property
- Non-public financial information
- Customer contracts with GitLab

While Personal Data is classified as Orange, there is an exception for GitLab Team Member names, their work email addresses, and their GitLab usernames, which are classified as Yellow. These two Personal Data elements are not considered high-risk or sensitive types of Personal Data. Given GitLab's value of transparency and because GitLab is public by default, most Team Member names are available [publicly](https://gitlab.com/close-modal). As they are often processed in support of everyday corporate operations, the application of Orange-level controls for these lower risk data elements would disproportionately inhibit GitLab's business functions.

Please be aware of how combining data elements could lead to impacting a Team Member's safety. For example, Team Member names are classified as Yellow, per the classification description below. But if you combine a Team Member's name along with their dates of travel and site for a work event, then you are possibly revealing that Team Member's exact location, which is Orange level Personal Data. Any document or Issue containing a Team Member's specific location should be set as "Confidential" in accordance with our Orange Data and Confidentiality Levels guidelines.

#### YELLOW
{style="color: #ffc107" #yellow}

Data and information that should not be made publicly available that is created and used in the normal course of business. Unauthorized access or disclosure could cause minimal risk or harm and/or adversely impact GitLab, its partners, employees, contractors, and customers.

Examples include:

- Asset registers
- General internal company communications
- Vendor contracts
- GitLab runbooks/work instructions/manuals/policies/procedures containing data NOT appropriate for public consumption
- GitLab Team Member names

#### GREEN{.text-success #green}

Data that is publicly shareable, and does not expose GitLab or its customers to any harm or material impact.

Examples include:

- GitLab handbook
  - Including most GitLab runbooks/work instructions/manuals/policies/procedures
- Public announcements
- [Public product information](https://docs.gitlab.com/ee/)

### Data Classification Standards

#### Credentials and access tokens are classified at the same level as the data they protect

Credentials such as passwords, personal access tokens, encryption keys, and session cookies derive their classification from the highest classification of the data they protect.

#### Combinations of data types may result in a higher system classification level

If there is more than one data type residing in a system, the system should be classified at the highest data classification level of the data being stored, transmitted or processed on that system.

#### Labeling

There is currently no internal requirement to label data according to this standard, however labels are encouraged. By labeling data according to classification level, individuals can quickly refer to this policy for proper handling.

## Exceptions

Exceptions to this policy will be tracked as per the Information Security Policy Exception Management Process.

## References

- Controlled Document Procedure
- [Data Classification Index](https://internal.gitlab.com/handbook/security/policies_and_standards/standards/data_classification/) (internal only)

---

## Password Security Standard

## Purpose

This document outlines information security password standards intended to protect GitLab information systems and other resources containing confidential (Red and Orange) GitLab data from unauthorized use, where technically feasible.

## Scope

Applies to all GitLab team members, contractors, advisors, and contracted parties interacting with GitLab computing resources and accessing confidential data.

## Roles & Responsibilities

| Role  | Responsibility |
|-----------|-----------|
| GitLab Team Members | Responsible for adhering to the requirements outlined in this standard |
| Security | Responsible for defining and monitoring implementation of these standards for critical applications |
| Security Management (Code Owners) | Responsible for approving significant changes and exceptions to these standards |

## Standard

Constructing secure passwords and ensuring proper password management is essential. GitLab's password standards are based, in part, on the recommendations by [NIST 800-63B](https://pages.nist.gov/800-63-3/sp800-63b.html). To learn what makes a password truly secure, read this [article](https://medium.com/peerio/how-to-build-a-billion-dollar-password-3d92568d9277) or watch this [conference presentation](https://www.youtube.com/watch?v=vudZnjp5Uq0&t=19183) on password strength.

**Note: If a system cannot support a specific configuration in this standard due to technical limitations, the configuration must be set to the closest possible setting that matches this standard. An exception must be opened [here](https://gitlab.com/gitlab-com/gl-security/security-assurance/governance-and-field-security/governance/security-governance), and an associated risk rating and exception review timeline will be assigned in accordance with the matrix in the request issue.**

### Password Requirements

- Minimum Length = 12 characters
- Special Characters = No
- Password Reuse = No
- Password expiration = No
- Multi-factor authentication (MFA) = Yes, whenever possible

To make a secure password you can remember, consider using a [combination of 5 or more random words](https://medium.com/peerio/how-to-build-a-billion-dollar-password-3d92568d9277#67c2) or generate in 1Password and store. This helps ensure the password isn't easily guessable and will be unique across sites.

### Password Management

- Passwords are to be kept private and secured.
- Individual account passwords are not to be shared.
- Passwords are not to be stored in clear text or be written down.
- Password "hints" are not to be used. If a password is forgotten, a mechanism must be in place to replace a password/passphrase with sufficient controls to verify the identity of the requester of the password reset.
- Passwords must be stored in a way that is resistant to offline attacks and must be salted and hashed using a suitable one-way key derivation function.
- If a password is required to be stored, it must be stored within an approved password or secrets manager.
- If an account or password is suspected to have been compromised, immediately report the incident to Security and promptly follow instructions.

### System Password Configuration Requirements

- For systems where a password can be configured the minimum password length needs to be set to 12 characters.
- The use of special characters is not required or even recommended.
- If a particular system requires a password history, configuration should be set for 25 remembered passwords.
- Passwords are not acceptable if they match the subsequent patterns, and must be checked against commonly used or expected patterns, including: known breached password lists, dictionary words, repetitive or sequential characters, or context specific words such as the name of the service, username, or derivatives thereof.
- System administrators of applications and/or devices must change default passwords.
- System administrators need to enable password strength on third party applications and/or tools, where applicable.
- For applications where a password is the only source of authentication, a password must be expired within a maximum of 90 calendar days.
- Systems should monitor and log failed login attempts.
- Information related to authentication failed login attempts need to be recorded within the application logs if technically feasible; such as: name, date, number of failed attempts, unique log identifier.
- Repeated failed login attempts need to trigger a temporary account lockout after 10 failed attempts. If the particular system will not support lockout after 10 attempts or less, the lockout needs to be configured to the minimum value allowed by the system. The lockout may end after a designated period of time, or require a manual unlock, depending on the profile of the application.
- [Multi Factor Authentication](https://en.wikipedia.org/wiki/Multi-factor_authentication) (MFA) must be enforced.

### Multi Factor Authentication (MFA or 2FA)

All GitLab team members are required to use [Multi-Factor Authentication](https://www.cisa.gov/resources-tools/resources/multi-factor-authentication-mfa) (MFA). Usage of MFA by GitLab team members is **required** for access to the production environment.

The table below ranks authenticator types by assurance level.
Not all MFA methods offer equivalent protection. The key security distinction is **phishing resistance**: whether authentication is cryptographically bound to the relying party origin, making credentials impossible to replay against a spoofed site.

GitLab team members should use the strongest method available to them.

| Assurance | Authenticator | Examples | Factor(s) (Have / Know / Are) | Phishing-Resistant | Hardware-Protected | Device-Bound | User-Verifying | Vulnerable To |
|---|---|---|---|:---:|:---:|:---:|:---:|---|
| **High** | FIDO2 Roaming Authenticator | YubiKey (FIDO2 mode), Google Titan | Have + Are or Know | ✅ | ✅ | ✅ | ✅ | Physical theft or loss |
| **High** | FIDO2 Platform Authenticator | Touch ID, Face ID, Windows Hello, Android Fingerprint | Have + Are or Know | ✅ | ✅ | ✅ | ✅ | Device compromise, physical access |
| **High** | Okta FastPass (biometric or PIN) | Okta Verify + FastPass | Have + Are or Know | ✅ | ✅ ¹ | ✅ | ✅ | Device compromise; device-presence-only mode does not satisfy MFA |
| **High** | Synced Passkey | 1Password, iCloud Keychain, Chrome/Google Password Manager | Have + Are or Know ² | ✅ | ❌ | ❌ | ✅ | Sync account or vault compromise |
| **Medium** | Push Notification | Okta Verify Push | Have (+ Are) ³ | ❌ | ✅ ¹ | — | ✅ | AiTM phishing, MFA fatigue (push bombing) |
| **Medium** | Hardware OTP Token | YubiKey OTP mode, RSA SecurID | Have | ❌ | ✅ | ✅ | ❌ | AiTM real-time phishing, physical loss |
| **Low** | TOTP / Soft Token | Okta Verify OTP, Google Authenticator, 1Password TOTP | Have | ❌ | ❌ | ❌ | ❌ | AiTM real-time phishing, seed theft |
| **Restricted** | SMS / Voice | — | Have | ❌ | ❌ | ❌ | ❌ | SIM swapping, SS7 interception, social engineering |
| **Not Permitted** | Security Question | Secret questions, account recovery prompts | Know | ❌ | ❌ | ❌ | ❌ | Guessing, social engineering, data breach exposure |
| **Not Permitted** | Password Hint | — | Know | ❌ | ❌ | ❌ | ❌ | Guessing, social engineering; by design reduces password entropy |

¹ Hardware protection is device-dependent; requires Okta Verify enrollment with Device Trust enabled.
² The passkey is Have; the vault or sync account protecting it requires Are or Know. The combined assurance depends on how that account is secured.
³ Biometric activation of the push approval is device and configuration dependent.

> **Note on biometrics:** Biometric prompts (Touch ID, Face ID) are activation mechanisms — they unlock the cryptographic authenticator. They are not authenticators themselves.

For a better understanding of how MFA fits into GitLab, refer to the Accounts and Passwords section, which includes pointers for setting up passwords, acquiring FIDO2 tokens, and links to further resources. Refer to the Tools and Tips page for more detailed information regarding FIDO2/WebAuthn and other 2FA methods.

#### Application Authentication Requirements

- Effective FY23 Q3, all third party applications that house GitLab confidential data are required to authenticate via Okta inline with GitLab's approach to centralized authentication and authorization. Security Notices will be required in all cases where Okta is not supported.
- Authentication to an application should contain multi-factor authentication (Token, OTP Generator, SSO, YubiKey).
- OIDC, SAML, WS-Federation after logging into an authentication portal is required where technically feasible (e.g. Okta).
- Authentication to an application should support individual users, not groups.

## Exceptions

Exceptions to this standard will be tracked as per the Information Security Policy Exception Management Process.

## References

None
