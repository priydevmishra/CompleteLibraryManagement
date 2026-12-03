# Security policy

## Reporting a vulnerability

Please **do not open a public issue** for security problems.

Use GitHub's **private vulnerability reporting** instead: go to *Security → Report a vulnerability* on this
repository. Include:
- what is affected (endpoint, class, configuration);
- steps to reproduce, or a proof of concept;
- the impact (for example "a student can read another student's fines").

You should get a reply within 7 days. Please give a reasonable time for a fix before disclosing publicly.

## Scope

In scope: this backend's code and default configuration, such as authentication, authorization, the OTP flows,
fine handling and data exposure.

Out of scope: your own deployment's AWS, MySQL or Redis setup, SMS provider accounts, and the separate frontend
repository.

## Security design

[docs/ARCHITECTURE.md §4](docs/ARCHITECTURE.md#4-security) explains how authentication, authorization, the
forced password change, OTP handling and secret management work.
