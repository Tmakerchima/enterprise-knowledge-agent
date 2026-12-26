# [Microsoft] 微软安全工程实践与威胁建模指南 (Security & Threat Modeling)

- **所属企业 / Company**: Microsoft Corporation
- **文档类别 / Category**: 信息安全与权限管理 (SECURITY)
- **访问权限 / Access Level**: ADMIN_ONLY
- **官方原文来源 / Official Source**: https://github.com/microsoft/code-with-engineering-playbook/tree/main/docs/security
- **公开协议 / License**: MIT License (Microsoft Code With Engineering Playbook)
- **中文导览摘要**: 摘录自微软官方开源工程安全手册（限管理员检索），详述软件安全工程规范、安全交战规则（Rules of Engagement）以及基于 STRIDE 方法的端到端威胁建模实战范例。

---

## Security Engineering Overview

## Security

Developers working on projects should adhere to industry-recommended standard practices for secure design and implementation of code. For the purposes of our customers, this means our engineers should understand the [OWASP Top 10 Web Application Security Risks](https://owasp.org/www-project-top-ten/), as well as how to mitigate as many of them as possible, using the resources below.

**If you are looking for a fast way to get started** evaluating your application or design, check out the "Secure Coding Practices Quick Reference" document below, which contains an itemized checklist of high-level concepts you can validate are being done properly. This checklist covers many common errors associated with the OWASP Top 10 list linked above, and should be the minimum amount of effort being put into security.

## Requesting Security Reviews

When requesting a security review for your application, please make sure you have familiarized yourself with the Rules of Engagement. This will help you to prepare the application for testing, as well as understand the scope limits of the test.

## Quick Resources

- [Secure Coding Practices Quick Reference](https://owasp.org/www-pdf-archive/OWASP_SCP_Quick_Reference_Guide_v2.pdf)
- [Web Application Security Quick Reference](https://owasp.org/www-pdf-archive//OWASP_Web_Application_Security_Quick_Reference_Guide_0.3.pdf)
- [Security Mindset/Creating a Security Program Quick Start](https://github.com/OWASP/Quick-Start-Guide/blob/master/OWASP%20Quick%20Start%20Guide.pdf?raw=true)
- Credential Scanning / Secret Detection
- Threat Modelling

## Azure DevOps Security

- [Security Engineering DevSecOps Practices](https://wiki.owasp.org/images/0/08/OWASP_SCP_Quick_Reference_Guide_v2.pdf)
- [Azure DevOps Data Protection Overview](https://learn.microsoft.com/en-us/azure/devops/organizations/security/data-protection?view=azure-devops)
- [Security and Identity in Azure DevOps](https://learn.microsoft.com/en-us/azure/devops/organizations/security/about-security-identity?view=azure-devops)
- [Security Code Analysis](https://secdevtools.azurewebsites.net/)

## DevSecOps

Introduce security to your project at early stages. The DevSecOps section covers security practices, automation, tools and frameworks as part of the application CI.

## OWASP Cheat Sheets

> Note: OWASP is considered to be the gold-standard in computer security information. OWASP maintains an extensive series of cheat sheets which cover all the OWASP Top 10 and more. Below, many of the more relevant cheat sheets have been summarized. To view all the cheat sheets, check out their [Cheat Sheet Index](https://github.com/OWASP/CheatSheetSeries/blob/master/Index.md).

- [Attack Surface Analysis](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Attack_Surface_Analysis_Cheat_Sheet.md)
- [Authorization Basics](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Authorization_Cheat_Sheet.md)
- [Content Security Policy (CSP)](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Content_Security_Policy_Cheat_Sheet.md)
- [Cross-Site Request Forgery (CSRF) Prevention](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.md)
- [Cross-Site Scripting (XSS) Prevention](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Cross_Site_Scripting_Prevention_Cheat_Sheet.md)
- [Cryptographic Storage](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Cryptographic_Storage_Cheat_Sheet.md)
- [Deserialization](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Deserialization_Cheat_Sheet.md)
- [Docker/Kubernetes (k8s) Security](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Docker_Security_Cheat_Sheet.md)
- [Input Validation](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Input_Validation_Cheat_Sheet.md)
- [Key Management](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Key_Management_Cheat_Sheet.md)
- [OS Command Injection Defense](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/OS_Command_Injection_Defense_Cheat_Sheet.md)
- [Query Parameterization Examples](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Query_Parameterization_Cheat_Sheet.md)
- [Server-Side Request Forgery Prevention](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Server_Side_Request_Forgery_Prevention_Cheat_Sheet.md)
- [SQL Injection Prevention](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/SQL_Injection_Prevention_Cheat_Sheet.md)
- [Unvalidated Redirects and Forwards](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Unvalidated_Redirects_and_Forwards_Cheat_Sheet.md)
- [Web Service Security](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/Web_Service_Security_Cheat_Sheet.md)
- [XML Security](https://github.com/OWASP/CheatSheetSeries/blob/master/cheatsheets/XML_Security_Cheat_Sheet.md)

## Recommended Tools

Check out the list of tools to help enable security in your projects.

> **Note:** Although some tools are agnostic, the below list is geared towards Cloud Native security, with a focus on Kubernetes.

- Vulnerability Scanning

  - [SonarCloud](https://sonarcloud.io/)
    - Integrates with Azure Devops with the click of a button.
  - [Snyk](https://github.com/snyk/snyk)
  - [Trivy](https://github.com/aquasecurity/trivy)
  - [Cloudsploit](https://github.com/aquasecurity/cloudsploit)
  - [Anchore](https://github.com/anchore/anchore-engine)
  - [Other tools from OWASP](https://owasp.org/www-community/Vulnerability_Scanning_Tools)
  - [See why you should check for vulnerabilities at all layers of the stack](https://sysdig.com/blog/image-scanning-best-practices/), as well as a couple of other useful tips to reduce surface area for attacks.

- Runtime Security

  - [Falco](https://github.com/falcosecurity/falco)
  - [Tracee](https://github.com/aquasecurity/tracee)
  - [Kubelinter](https://github.com/stackrox/kube-linter)
    - May not fully qualify as runtime security, but helps ensure you're enabling best practices.

- Binary Authorization

  Binary authorization can happen both at the docker registry layer, and runtime (ie: via a K8s admission controller).
  The authorization check ensures that the image is signed by a trusted authority. This can occur for both (pre-approved) 3rd party images,
  and internal images. Taking this a step further the signing should occur _only_ on images where all code has been reviewed and approved.
  Binary authorization can both reduce the impact of damage from a compromised hosting environment, and the damage from malicious insiders.

  - [Harbor](https://github.com/goharbor/harbor/)
    - [Operator available](https://github.com/goharbor/harbor-operator)
  - [Portieris](https://github.com/IBM/portieris)
  - [Notary](https://github.com/theupdateframework/notary)
    - Note harbor leverages notary internally.
  - [TUF](https://github.com/theupdateframework/tuf)

- Other K8s Security

  - [OPA](https://github.com/open-policy-agent/opa), [Gatekeeper](https://github.com/open-policy-agent/gatekeeper), and the [Gatekeeper Library](https://github.com/open-policy-agent/gatekeeper-library/tree/master/library)
  - [cert-manager](https://github.com/jetstack/cert-manager) for easy certificate provisioning and automatic rotation.
  - [Quickly enable mTLS between your microservices with Linkerd](https://linkerd.io/2/features/automatic-mtls/).

## Resources

- Non-Functional Requirements Guidance

---

## Security Rules of Engagement

## Application Security Analysis: Rules of Engagement

When performing application security analysis, it is expected that the tester follow the *Rules of Engagement* as laid out below. This is to standardize the scope of application testing and provide a concrete awareness of what is considered "out of scope" for security analysis.

## Rules of Engagement - For Those Requesting Review

* Web Application Firewalls can be up and configured, but do not enable any automatic blocking. This can greatly slow down the person performing the test.
* Similarly, if a service is running on a virtual machine, ensure services such as `fail2ban` are disabled.
* You cannot make changes to the running application until the test is complete. This is to prevent accidentally breaking an otherwise valid attack in progress.
* Any review results are not considered as "final". A security review should always be performed by a security team orchestrated by the customer prior to moving an application into production. If a customer requires further assistance, they can engage Premier Support.

## Rules of Engagement - For Those Performing Tests

* Do not attempt to perform Denial-of-Service attacks or otherwise crash services. Heavy active scanning is tolerated (and is assumed to be somewhat of a load test) but deliberate takedowns are not permitted.
* Do not interact with human beings. Phishing credentials or other such client-side attacks are off-limits. Detailing XSS and similar attacks is encouraged as a part of the test, but do not leverage these against internal users or customers.
* Attack from a single point. Especially if the application is currently in the customer's hands, provide the IP address or hostname of the attacking host to avoid setting off alarms.

---

## Threat Modeling Principles

## Threat Modeling

Threat modeling is an effective way to help secure your systems, applications, networks, and services. It's a systematic approach that identifies potential threats and recommendations to help reduce risk and meet security objectives earlier in the development lifecycle.

## Threat Modeling Phases

1. *Diagram*
    Capture all requirements for your system and create a data-flow diagram
2. *Identify*
    Apply a threat-modeling framework to the data-flow diagram and find potential security issues. Here we can use [STRIDE framework](https://learn.microsoft.com/en-us/training/modules/tm-use-a-framework-to-identify-threats-and-find-ways-to-reduce-or-eliminate-risk/1b-threat-modeling-framework) to identify the threats.
3. *Mitigate*
    Decide how to approach each issue with the appropriate combination of security controls.
4. *Validate*
    Verify requirements are met, issues are found, and security controls are implemented.

Example of these phases is covered in the threat modelling example.
More details about these phases can be found at [Threat Modeling Security Fundamentals.](https://learn.microsoft.com/en-us/training/paths/tm-threat-modeling-fundamentals/)

## Threat Modeling Example

   Here is an example of a threat modeling document which talks about the architecture and different phases involved in the threat modeling. This document can be used as reference template for creating threat modeling documents.

## Resources

* [Threat Modeling](https://www.microsoft.com/en-us/securityengineering/sdl/threatmodeling)
* [Microsoft Threat Modeling Tool](https://learn.microsoft.com/en-us/azure/security/develop/threat-modeling-tool)
* [STRIDE (Threat modeling framework)](https://learn.microsoft.com/en-us/training/modules/tm-use-a-framework-to-identify-threats-and-find-ways-to-reduce-or-eliminate-risk/1b-threat-modeling-framework)

---

## Threat Modeling Worked Example

## Threat Modelling Example

This document covers the threat models for a sample project which takes video frames from video camera and process these frames on IoTEdge device and send them to Azure Cognitive Service to get the audio output.
 These models can be considered as reference template to show how we can construct threat modeling document. Each of the labeled entities in the figures below are accompanied by meta-information which describe the threats, recommended mitigations, and the associated security principle or goal.

## Architecture Diagram

## Assets

| Asset                                   | Entry Point    | Trust Level                        |
|-----------------------------------------|----------------|------------------------------------|
| Azure Blob Storage                      | Http End point | Connection String                  |
| Azure Monitor                           | Http End Point | Connection String                  |
| Azure Cognitive Service                 | Http End Point | Connection String                  |
| IoTEdge Module: M1                      | Http End Point | Public Access (Local Area Network) |
| IoTEdge Module: M2                      | Http End Point | Public Access (Local Area Network) |
| IoTEdge Module: M3                      | Http End Point | Public Access (Local Area Network) |
| IoTEdge Module: IoTEdgeMetricsCollector | Http EndPoint  | Public Access (Local Area Network) |
| Application Insights                    | Http End Point | Connection String                  |

## Data Flow Diagram

- Client Browser makes requests to the M1 IoTEdge module. Browser and IoTEdge device are on same network, so browser directly hits the webapp URL.
- M1 IoTEdge module interacts with other two IoTEdge modules to render live stream from video device and display order scanning results via WebSockets.
- IoTEdge modules interact with Azure Cognitive service to get the translated text via OCR and audio stream via Text to Speech Service.
- IoTEdge modules send telemetry information to application insights.
- IoTEdge device is deployed with IoTEdge runtime which interacts with IoTEdge hub for deployments.
- IoTEdge module also sends some data to Azure storage which is required for debugging purpose.
- Cognitive service, application insights and Azure Storage are authenticated using connection strings which are stored in GitHub secrets and deployed using CI/CD pipelines.

## Threat List

## Assumptions

- Secrets like ACR credentials are stored in GitHub secrets store which are deployed to IoTEdge Device by CI/CD pipelines. However, CI/CD pipelines are out of scope.

## Threats

| Vector                                  | Threat                                                                                                                                                                                                                                   | Mitigation    |
|-----------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------|
| (1) Sniff                               | Unencrypted data can be intercepted in transit                                                                                                                                                                                           | Not Mitigated |
| (2) Access to M1 IoT Edge Module        | Unauthorized Access to M1 IoT Edge Module                                                                                                                                                                                                | Not Mitigated |
| (3) Access to M2 IoT Edge Module        | Unauthorized Access to M2 IoT Edge Module                                                                                                                                                                                                | Not Mitigated |
| (4) Access to M3 IoT Edge Module        | Unauthorized Access to M3 IoT Edge Module                                                                                                                                                                                                | Not Mitigated |
| (5) Steal Storage Credentials           | Unauthorized Access to M2 IoTEdge Module where database secrets are used                                                                                                                                                                 | Not Mitigated |
| (6) Denial Of Service                   | Dos attack on all IoTEdge Modules since there is no Authentication                                                                                                                                                                       | Not Mitigated |
| (7) Tampering with Log data             | Application Insights is connected via Connection String which is stored in .env file on the IoTEdge device. Once user gains access to the device, .env file can be read and attacker can tamper the log data.                            | Not Mitigated |
| (8) Tampering with video camera device. | Video camera path is stored in .env file on the IoTEdge device. Once user gains access to the device, .env file can be read and attacker can tamper the video feed or use another video source or fake video stream.                     | Not Mitigated |
| (9) Spoofing Tampering                  | Azure IoT Hub connection string is stored in .env file on IoTEdge Device. Once user gains access to the device, .env file can be read and attacker cause Dos attacks on IoTHub                                                           | Not Mitigated |
| (10) Denial of Service DDOS attack      | Azure Cognitive Service connection string is stored in .env file on IoTEdge Device. Once user gains access to the device, .env file can be read and attacker cause DoS attacks on Azure Cognitive Service                                | Not Mitigated |
| (11) Tampering with Storage             | Storage connection string is stored in .env file on the IoTEdge device. Once user gains access to the device, .env file can be read and attacker can tamper data on storage or read from the storage.                                    | Not Mitigated |
| (12) Tampering with Storage             | Cognitive Service connection string is stored in .env file on the IoTEdge device. Once user gains access to the device, .env file can be read and attacker use cognitive service API's for his own purpose causing increase cost to use. | Not Mitigated |

## Threat Model
