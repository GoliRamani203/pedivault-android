# PediVault

PediVault is a security-first Android application for managing pediatric medical profiles and sharing scoped health records with clinicians through parent-authorized, time-bound **QR** and **OTP** sessions.

## Overview

Parents often need to share specific child health information—such as blood group, allergies, emergency contacts, immunizations, or lab statuses—during clinic visits or emergencies without exposing full records permanently. PediVault enforces granular, category-level consent backed by cryptographic token hashing and hardened Cloud Firestore security rules.

## Key Features

- **Google Authentication:** Secure parent sign-in via Firebase Authentication.
- **Scoped Child Health Profiles:** Store structured pediatric records (`dateOfBirth`, `bloodGroup`, `allergies`, `emergencyContactName`, `emergencyContactPhone`, `notes`) under strictly owner-isolated user collections.
- **Granular Category Selection:** Choose exact data categories (`PROFILE`, `BLOOD_GROUP`, `ALLERGIES`, `EMERGENCY_CONTACT`, `NOTES`, `IMMUNIZATIONS`, `PRESCRIPTIONS`, `LAB_REPORTS`) to include in a read-only `scopedSnapshot`.
- **Dual Time-Bound Sharing Modes:**
  - **QR Mode:** Generates a single-session QR token hashed with SHA-256 (`qrTokenHash`), supporting active token rotation (`qrRotatedAt`) and instant revocation.
  - **OTP Mode:** Generates a hashed one-time passcode (`otpHash`) and non-enumerable lookup pointers (`otp_lookups`, `parent_ref_lookups`) with a strict 5-attempt lockout cap.
- **Automatic Expiration & Instant Revocation:** Sessions support 15-, 30-, or 60-minute windows and can be revoked immediately by the owning parent.

## Architecture & Data Model

PediVault uses a named Cloud Firestore database (`ai-studio-android-pedivaul-467e37ad-8c00-4743-a051-893e42d6193d`) with strict schema validation (`rules_version = '2';`):

- `users/{userId}` — Owner profile metadata (`PARENT` / `VIEWER` roles).
- `users/{userId}/children/{childId}` — Owner-scoped pediatric medical records.
- `share_sessions/{sessionId}` — Ephemeral sharing sessions containing `scopedSnapshot`, `selectedCategories`, `mode` (`QR` or `OTP`), attempt counters, and server timestamps (`createdAt`, `updatedAt`, `expiresAt`).
- `otp_lookups/{otpHash}` & `parent_ref_lookups/{refHash}` — SHA-256 indexed lookup documents with `list` disabled to prevent session enumeration.

## Tech Stack

- **Platform:** Android (`com.aistudio.applet.xclamm`)
- **Backend & Auth:** Firebase Authentication, Cloud Firestore (Named Database)
- **Security:** Firestore Security Rules v2, SHA-256 token & lookup hashing, SHA-1/SHA-256 app signing verification

## Setup & Configuration

1. **Clone the repository:**
   ```bash
   git clone [https://github.com/GoliRamani203/pedivault-android.git](https://github.com/GoliRamani203/pedivault-android.git)
