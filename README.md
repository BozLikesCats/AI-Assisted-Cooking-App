# COMP3011J Mobile Computing  
# Android Application Term Project

See the [project outline](docs/project-outline.md) and [review feedback](docs/feedback.md) for the team's scope and course requirements. Current setup and verification commands are in the [Android app guide](app/APP_README.md).

The latest implementation/deployment update is dated **18 November 2026**: email accounts, owner-scoped offline storage and cloud synchronization are implemented, the account backend is deployed, and Google SMTP is configured. A real verification-code request succeeded and the owner confirmed receipt. Real app registration/login/reset and two-device cloud acceptance remain pending. See the [account service guide](backend/README.md), [Weekly Progress](docs/weekly-progress.md) for dated verification, [Technical Decisions](docs/technical-decisions.md) for implementation reasons, and [contribution evidence](CONTRIBUTION.md) for member-review boundaries.

Earlier W6 AI/device notes and the [draft contract](contracts/ai/w6-v0/README.md) describe historical work. Their separate local plan/execution files are no longer tracked; current production setup uses the [direct model contract](contracts/ai/alpha-direct-v1/README.md), not the historical gateway. Real-device and live-model acceptance remain separate from fixed tests.

The Alpha-specific instructions require a Moodle ZIP containing an MP4 of at most five minutes, a 1-2 page progress PDF and updated PowerPoint slides. Source code belongs on the group GitHub repository, not in that ZIP. Keep weekly progress and technical decisions current. These Alpha-specific instructions supersede older generic package guidance.

**Alpha deadline: 8 November 2026 at 23:59, Beijing time (Asia/Shanghai, UTC+08:00)**, corrected and confirmed by the project owner on 8 November. It replaces the old 26 October planning target. The actual upload receipt remains separate evidence of submission.

## Open and run the Android app

In Android Studio, choose **File → Open → `Group_26/app`**. This folder contains `settings.gradle.kts` and `gradlew.bat`; its `app` child is the Android application module. The repository root `Group_26` contains course documents and is not itself a Gradle project.

Use **JDK 17** for Gradle, wait for sync to finish, select the **app** run configuration and an Android device, then press Run. If Run is disabled or no app configuration appears, see [Android Studio troubleshooting](app/APP_README.md#build-and-run).


## Project Overview

This repository contains the Android application project developed as part of the **COMP3011J Mobile Computing** module.

The objective of this project is to design, implement, and evaluate an Android application that solves a meaningful problem and demonstrates effective use of Android development technologies.

The project should demonstrate the ability to:

- Analyse a problem and identify a suitable mobile solution
- Design and implement an Android application
- Apply appropriate programming and software engineering practices
- Develop a useful and well-designed application for users


A strong application should demonstrate integration between the following four main aspects:

1. **Data Input**
2. **Data Processing**
3. **Data Storage**
4. **Data Output / User Interface**

These components should work together to provide meaningful value to the user.


---

# Team Information

Each project group consists of **three students**.

All team members must complete:

```
docs/team-members.md
```

The team information file should include:

- Student names
- Student IDs
- GitHub usernames
- Individual responsibilities
- Assigned project roles


Each student must use their own GitHub account when contributing to the repository.

GitHub activity, commit history, and individual interviews will be considered when evaluating individual contributions.


---

# Team Collaboration Guidelines

To ensure effective teamwork:

- Divide tasks clearly between team members.
- Commit changes regularly throughout development.
- Use meaningful commit messages.
- Document important development decisions.
- Maintain communication and coordination within the team.
- Ensure that every team member contributes throughout the project lifecycle.


Examples of meaningful commit messages:

Good:

```
Add user authentication screen
Implement database connection
Fix RecyclerView display issue
```

Avoid:

```
update
test
final
changes
```


---

# Repository Documentation

The following documents must be maintained during the project:


| Document | Purpose |
|---|---|
| `docs/team-members.md` | Team members, roles, and responsibilities |
| `docs/project-outline.md` | Project idea, related applications, features, and development plan |
| `docs/weekly-progress.md` | Weekly progress updates and completed tasks |
| `docs/technical-decisions.md` | Important implementation decisions |
| `docs/feedback.md` | Feedback provided during project reviews, interviews, and milestone evaluations |
| `CONTRIBUTION.md` | Individual contribution tracking |

Students should update these documents throughout the project development process.


---

# Application Development Requirements

The application should demonstrate the following:


## 1. Data Input

The application should obtain useful information from appropriate sources.

Examples:

- User input
- Forms
- Images
- Camera
- Location services
- Sensors
- External APIs
- Device information


Consider:

- Is the input process intuitive?
- Is validation implemented?
- Can users easily correct mistakes?


---

## 2. Data Processing

The application should provide meaningful processing beyond simply collecting and displaying information.

Examples:

- Searching
- Filtering
- Sorting
- Calculations
- Recommendations
- Classification
- Data analysis
- Notifications
- Personalisation
- AI-assisted processing where appropriate


The processing should provide clear added value to the user.


---

## 3. Data Storage

The application should use suitable storage solutions depending on project requirements.

Possible approaches:

- Room Database
- SQLite
- DataStore
- Local files
- Cloud databases
- Backend services
- External storage solutions


Students should consider:

- What data needs to be stored?
- How data is retrieved and updated?
- Data security and privacy considerations


---

## 4. Data Output and UI/UX

The application should present information clearly and effectively.

Examples:

- Screens
- Lists
- Cards
- Charts
- Maps
- Notifications
- Dialogs
- Interactive components


The design should consider:

- Navigation
- Layout consistency
- User experience
- Accessibility
- Different screen sizes
- Error handling


---

# Project Planning and Development Stages

Each team should maintain a clear development plan.

Important project stages include:


| Stage | Expected Progress |
|---|---|
| Project Outline | Application idea, related apps, features, technologies, and development plan |
| Alpha Submission | Initial working version with main functionality implemented |
| Beta Submission | Improved version with additional features, testing, and refinement |
| Final Submission | Complete application, documentation, and demonstration |


The exact submission requirements and deadlines will be communicated through the module.


---

# Use of Open Source Code, APIs, and AI Tools

Students are encouraged to use appropriate:

- Open-source libraries
- External APIs
- Development tools
- AI-assisted development tools


Examples:

- Firebase
- Room Database
- Retrofit
- Google APIs
- AI tools for development assistance


However:

- Students must understand the code they use.
- All reused resources must be properly acknowledged.
- Students are responsible for testing and validating any generated or reused code.
- Do not include code or resources without checking their licence requirements.


---

# Repository Structure

The repository should follow the structure below:


```
.
├── app/
│   └── Android application source code
│
├── docs/
│   ├── team-members.md
│   ├── project-outline.md
│   ├── weekly-progress.md
│   ├── technical-decisions.md
│   └── feedback.md
│
├── README.md
│
└── CONTRIBUTION.md
```


---

# GitHub Usage Rules

Each team must:

✅ Use GitHub throughout the project  
✅ Push updates regularly  
✅ Maintain meaningful commit history  
✅ Track progress continuously  
✅ Keep documentation updated  


Do not upload:

- Passwords
- API keys
- Private credentials
- Personal sensitive information


---

# Final Reminder

The aim of this project is not only to create an application that works.

A successful project should demonstrate:

- A clear problem and useful solution
- Good Android development practices
- Effective teamwork
- Continuous improvement
- Technical understanding
- A well-designed user experience


Good luck with your project!
