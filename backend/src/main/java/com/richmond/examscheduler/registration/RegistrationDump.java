package com.richmond.examscheduler.registration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Standalone check on a Proof of Registration, for when the portal's export
 * changes shape.
 *
 * <pre>
 *   mvn -q compile exec:java \
 *       -Dexec.mainClass=com.richmond.examscheduler.registration.RegistrationDump \
 *       -Dexec.args="/path/registration.pdf"
 * </pre>
 *
 * <p>Prints the extracted text and what was read out of it. The course count is
 * the thing to check: a student knows how many they registered for, and the
 * parser agreeing with them is the whole test.
 */
public final class RegistrationDump {

    private RegistrationDump() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 1) {
            System.err.println("usage: RegistrationDump <registration.pdf> [--raw]");
            System.exit(2);
        }
        byte[] pdf = Files.readAllBytes(Path.of(args[0]));
        if (args.length > 1 && args[1].equals("--raw")) {
            System.out.println("=== EXTRACTED TEXT ===");
            System.out.println(com.richmond.examscheduler.parser.PdfTextExtractor.extract(pdf));
        }
        Registration registration = new RegistrationParser().parse(pdf);

        System.out.println("=== READ ===");
        System.out.printf("  student   : %s (%s)%n",
                registration.studentName(), registration.studentNumber());
        System.out.printf("  standing  : Level %d, semester %d, %d%n",
                registration.level(), registration.semester(), registration.academicYear());
        System.out.printf("  courses   : %d%n", registration.courses().size());
        for (Registration.RegisteredCourse course : registration.courses()) {
            System.out.printf("      %-10s %s%n", course.code(), course.title());
        }
    }
}
