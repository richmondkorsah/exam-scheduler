/**
 * The API's vocabulary, derived from the backend rather than written by hand.
 *
 * Every type here is an alias of a schema in `api-types.ts`, which is generated
 * from the running backend's OpenAPI document by `npm run api:types`. Nothing in
 * this file describes a shape; it only gives the generated schemas the names the
 * app already uses.
 *
 * That indirection is the point. These were hand-written until a field was
 * renamed on the server -- `RegisteredCourse.code`, which the frontend had as
 * `courseCode` -- and TypeScript had no way to notice, because a hand-written
 * type that claims a field the JSON does not have is a statement the compiler
 * cannot check. It surfaced in the browser as "can't access property
 * toUpperCase of undefined". Aliased this way, the same rename is a build error.
 *
 * Regenerate after any change to a controller or DTO:
 *
 *     cd backend && ./mvnw spring-boot:run     # the doc comes from the app
 *     cd frontend && npm run api:types
 */
import type { components } from '@/api-types'

type Schemas = components['schemas']

export type CourseOption = Schemas['CourseOption']
export type UploadSummary = Schemas['UploadSummary']
export type ScheduledExam = Schemas['ScheduledExam']
export type SittingOverride = Schemas['SittingOverride']
export type SchedulePreview = Schemas['SchedulePreview']

export type ScheduleHeader = Schemas['ScheduleHeader']
export type RegisteredCourse = Schemas['RegisteredCourse']
export type RegistrationSchedule = Schemas['RegistrationSchedule']
