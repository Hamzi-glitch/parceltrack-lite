#!/bin/sh
# Quick local run: in-memory H2 database plus demo accounts.
# Data is wiped when the app stops. Local use only - never for deployment.
# For the real demo, use MySQL: ./mvnw spring-boot:run (see README).
cd "$(dirname "$0")" || exit 1
exec ./mvnw spring-boot:run -Plocal-h2 -Dspring-boot.run.profiles=h2 -Dspring-boot.run.jvmArguments=-DSEED_DEMO_USERS=true
