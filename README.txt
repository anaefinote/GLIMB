GLMB / The Agreement — Eight-Layer COIL GPU Demo

Install:
Extract this ZIP into C:\\GLMB, preserving its folder structure.

The new class is:
glmb-backend-lwjgl/src/main/java/com/glmb/backend/lwjgl/LwjglAgreementCoilEightLayerDemo.java

It does not replace or modify LwjglAgreementCoilFirstPassDemo.java.

Build and run from PowerShell:

cd C:\\GLMB
mvn clean test
mvn -pl glmb-backend-lwjgl -am install -DskipTests
mvn -f glmb-backend-lwjgl\\pom.xml dependency:build-classpath "-Dmdep.outputFile=target\\classpath.txt"
java -cp "glmb-backend-lwjgl\\target\\classes;$(Get-Content glmb-backend-lwjgl\\target\\classpath.txt)" com.glmb.backend.lwjgl.LwjglAgreementCoilEightLayerDemo

The demo seeds eight matching 32x32 packed RGBA state targets, runs two
ordered top-to-bottom COIL frames, swaps source/destination target arrays,
and reads back the center pixel from every layer.

This is an integration test using a deterministic Gaussian seed fixture and
the COIL shader equations. It is not yet the complete Processing application
or the full original runtime configuration.
