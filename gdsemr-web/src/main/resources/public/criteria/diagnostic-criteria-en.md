# DEXA Interpretation Criteria and Reimbursement Algorithm

> **As of**: 2026-12-06 · **Single source of truth**: `docs/RULES.md`
> **Status**: Provisional until physician sign-off. Confirm reimbursement against the notice in force and the individual patient record.

> **Standards applied**
> 1. MOHW / HIRA notice No. 2025-132 (effective 2025-06-01)
> 2. ISCD 2023 Adult Official Positions
> 3. WHO 1994 Diagnostic Criteria for Osteoporosis

---

## ① Executive summary

| Area | Core criterion | Details |
|---|---|---|
| **1. Score selection** (SCORE-SEL-01) | • **T-score**: men ≥ 50, postmenopausal women, bilateral oophorectomy<br>• **Z-score**: men < 50, women < 40, premenopausal women<br>• **Pending**: women ≥ 40 with unknown menopause status, missing sex or age | • Z ≤ -2.0: "below the expected range for age" (consider secondary causes)<br>• Z > -2.0: "within the expected range for age"<br>• Do not use "osteoporosis" as a diagnosis for Z-score patients |
| **2. WHO classification** (WHO-THR-01) | • **Normal**: T ≥ -1.0<br>• **Osteopenia**: -2.5 < T < -1.0<br>• **Osteoporosis**: T ≤ -2.5 | • Uses the **clinical T** (composite row preferred for spine) and the lower femur site<br>• Exact BigDecimal comparison |
| **3. Lumbar spine L1–L4** (Notice 2025-132) | • **Reimbursement value**: arithmetic mean of valid segments<br>• **At least 2 valid segments**: if 3 or more are excluded, use the femur<br>• **Non-contiguous allowed**: e.g. L1 + L3 if 2 or more | • For contiguous segments, the device composite row is the clinical T; the mean is attached for reference<br>• Adjacent T difference ≥ 1.0 raises an audit warning<br>• Exclusion requires a reason code and a detailed reason |
| **4. Femur site** (DIAG-SITE-01) | • **Site**: lower of femoral neck and total hip<br>• **Not accepted alone**: Ward's and trochanter | • A claim based on Ward's or trochanter alone risks full denial |
| **5. Reimbursement basis** (LUMBAR-HIRA-2025) | • **Basis T**: lower of the spine arithmetic mean T and the femur T<br>• **Threshold**: T ≤ -2.5 | • The clinical T (WHO class) and the reimbursement T can differ<br>• Physician makes the final decision |
| **6. Denosumab and follow-up timing** (DMAB-INT-01 etc.) | • **Denosumab**: 180-day (6-month) interval<br>• **DXA follow-up**: 365-day (1-year) interval<br>• **Early window**: 28 days | • Early within 28 days needs a documented reason in the record<br>• Early beyond 28 days risks full denial<br>• A DXA before 180 days after an injection cannot assess drug effect |

---

## ② Score selection (SCORE-SEL-01)

Choose the score from sex, age, menopausal status and oophorectomy history.
Do not guess. If the data are unclear, the case is **pending (REVIEW_REQUIRED)**.

| Patient group | Basis | WHO class applied | Rationale |
|---|---|:---:|---|
| Under 18 | Z-score | No | Growth and BMD change make T inappropriate |
| Men ≥ 50 | T-score | Yes | WHO T classification |
| Men < 50 | Z-score | No | Compared with age expectation |
| Postmenopausal women (natural) | T-score | Yes | Estrogen loss; osteoporosis diagnosis |
| Women with bilateral oophorectomy (BSO) | T-score | Yes | Recognized as surgical menopause |
| Women < 40 (menopause not relevant) | Z-score | No | Treated as premenopausal (project provisional rule) |
| Women ≥ 40, premenopausal | Z-score | No | Reported on the Z basis |
| Women ≥ 40, menopause not entered | Pending | Pending | No assumption; physician check prompt |
| Missing sex or age | Pending | Pending | Required demographics missing |

> **Z-score wording (ZSCORE-LOW-01)**
> - Z ≤ -2.0: "below the expected range for age - consider secondary causes"
> - Z > -2.0: "within the expected range for age"
> - Z-score patients do not receive an "osteoporosis" diagnosis.

---

## ③ WHO classification (WHO-THR-01)

Apply the WHO classification to T-score patients. The input is the **clinical T** (composite row preferred for spine) and the lower femur site.

| Class | T-score boundary | Meaning |
|---|:---:|---|
| **Normal** | T ≥ -1.0 | Normal BMD |
| **Osteopenia** | -2.5 < T < -1.0 | Lifestyle advice; conditional judgment including fracture history |
| **Osteoporosis** | T ≤ -2.5 | Treatment recommended. Reimbursement follows ⑥ |

---

## ④ Lumbar spine (AP L1–L4) (LUMBAR)

The HIRA reimbursement value (arithmetic mean) and the ISCD clinical value (device composite row) are kept **separate**.
(Full rules: `docs/RULES.md`)

### Checklist (rule IDs)

- [ ] **LUMBAR-BASE-01** Base sites are the L1–L4 anteroposterior (AP) spine measurements.
- [ ] **LUMBAR-MIN-01** At least 2 valid segments are required. If 3 or more are excluded, the spine is unusable and the femur is used.
- [ ] **LUMBAR-ADJ-01** An adjacent T difference ≥ 1.0 raises a warning and marks an exclusion candidate. Compared on raw values.
- [ ] **LUMBAR-EXCL-01** A difference alone does not trigger automatic exclusion. The physician must confirm and select a reason (prevents cherry-picking).
- [ ] **LUMBAR-EXCL-02** Exclusion requires both a standard reason code and a detailed reason.
- [ ] **LUMBAR-HIRA-2025** The reimbursement value is the arithmetic mean of valid segments. Non-contiguous segments are allowed if 2 or more.
- [ ] **LUMBAR-ISCD-01** The clinical T is the composite row T for contiguous segments. Non-contiguous segments have no composite row, so the mean is used with a warning.
- [ ] **LUMBAR-REVIEW-01** Segments with missing T or REQUIRES_REVIEW are excluded from automatic evaluation.

### Outcome by valid-segment set

| Valid segments | Excluded | Reimbursement value (HIRA mean) | Clinical T (ISCD composite row) | Note |
|---|---|---|---|---|
| L1, L2, L3, L4 | none | Mean of L1–L4 | Device L1–L4 composite row | Standard four-level |
| L1, L2, L3 | L4 | Mean of L1–L3 | Device L1–L3 composite row | Composite row attached for reference |
| L2, L3, L4 | L1 | Mean of L2–L4 | Device L2–L4 composite row | Composite row attached for reference |
| L1, L2 | L3, L4 | Mean of L1–L2 | Device L1–L2 composite row | Minimum contiguous pair |
| L2, L3 | L1, L4 | Mean of L2–L3 | Device L2–L3 composite row | Minimum contiguous pair |
| L3, L4 | L1, L2 | Mean of L3–L4 | Device L3–L4 composite row | Minimum contiguous pair |
| L1, L3 (non-contiguous) | L2, L4 | Mean of L1, L3 | No composite row; mean used | Non-contiguous warning |
| L1, L4 (non-contiguous) | L2, L3 | Mean of L1, L4 | No composite row; mean used | Non-contiguous warning |
| L2, L4 (non-contiguous) | L1, L3 | Mean of L2, L4 | No composite row; mean used | Non-contiguous warning |
| ≤ 1 | ≥ 3 | Spine not usable | Spine not usable | Use femur alone |

> **Two values, kept apart (as implemented)**
> - Clinical T (`selectedScore`, `clinicalTScore`): used for WHO classification and worst T.
> - Reimbursement mean T (`meanTScore`): shown in the report and used for the reimbursement basis.
> - Near a WHO boundary the two can lead to different classes and reimbursement outcomes. Physician review is required.

---

## ⑤ Femur (DIAG-SITE-01)

| Site | Accepted for diagnosis | Rule |
|---|:---:|---|
| Femoral neck | Yes | Lower T of neck and total hip |
| Total hip | Yes | Lower T of neck and total hip |
| Ward's triangle | No (alone) | Not usable alone, even if lower (claim denial risk) |
| Trochanter | No (alone) | Not usable alone, even if lower (claim denial risk) |

---

## ⑥ Reimbursement basis

- [ ] If the spine is usable, take the spine **arithmetic mean T** (LUMBAR-HIRA-2025). Otherwise omit it.
- [ ] Take the femur T (lower of neck and total).
- [ ] If the lower of these two is **T ≤ -2.5**, mark the patient as eligible for reimbursement.
- [ ] Show the "reimbursement T-score" in the report alongside the clinical result.

> **Note**: The reimbursement basis (mean) and the WHO basis (clinical T) are different values. Where the osteoporosis diagnosis and reimbursement eligibility disagree, the physician must check.

---

## ⑦ Denosumab and follow-up timing (DMAB / SCAN)

| Check | Standard interval | Early window | Denial prevention |
|---|:---:|:---:|---|
| Next denosumab dose | 180 days (6 months) | Within 28 days | Reason required; omission risks denial |
| Next follow-up DXA | 365 days (1 year) | Within 28 days | Reason required; omission risks denial |
| DXA after injection | At least 180 days after the dose | — | Earlier than 6 months cannot assess drug effect |

> **Implementation note**: Timing is decided by `DenosumabRuleEngine`. The scan-timing class `TherapyScheduleRules` is not connected to the interpretation pipeline (see open items in `docs/RULES.md`).

---

## ⑧ Open items (physician review)

- [ ] Premenopausal assumption for women under 40 (user provisional decision, 2026-11-26)
- [ ] Pediatric boundary age: currently 18; ISCD uses 20, to be reviewed
- [ ] Approval of the "consider secondary causes" wording for Z ≤ -2.0
- [ ] Denosumab interval: calendar 6 months versus 180 days
- [ ] **Reimbursement basis**: decide whether to use the mean T or the clinical T
