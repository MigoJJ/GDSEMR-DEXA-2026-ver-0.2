package com.gdsemr.dexa.app.ui;

import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;

class DiagnosticReferenceTest {
    @Test
    void bundledReferenceCanBeReadInTheViewer() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/reference/diagnostic-reference.docx")) {
            assertThat(input).isNotNull();
            String text = DexaMainView.readReferenceText(input.readAllBytes());
            assertThat(text).contains("GDSEMR-DEXA 진단 기준 참고서", "판정 점수 선택", "의사");
        }
    }

    @Test
    void bundledProliaDocumentCanBeReadInTheViewer() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/reference/prolia.docx")) {
            assertThat(input).isNotNull();
            byte[] document = input.readAllBytes();
            assertThat(DexaMainView.readReferenceText(document)).isNotBlank();
            var xml = DexaMainView.readDocumentXml(document);
            var tables = xml.getElementsByTagNameNS("http://schemas.openxmlformats.org/wordprocessingml/2006/main", "tbl");
            assertThat(tables.getLength()).isEqualTo(2);
            var firstTable = (org.w3c.dom.Element) tables.item(0);
            assertThat(firstTable.getElementsByTagNameNS("http://schemas.openxmlformats.org/wordprocessingml/2006/main", "tr").getLength()).isEqualTo(5);
        }
    }

    @Test
    void bundledKoreanDiagnosticCriteriaCanBeRead() throws Exception {
        String text = DexaMainView.loadReferenceString("/reference/diagnostic-criteria-ko.txt");
        assertThat(text).isNotBlank();
        assertThat(text).contains(
                "공고 제2025-132호",
                "SCORE-SEL-01",
                "WHO-THR-01",
                "워드삼각 (Ward's)",
                "데노수맙(프롤리아)"
        );
    }

    @Test
    void bundledEnglishDiagnosticCriteriaCanBeRead() throws Exception {
        String text = DexaMainView.loadReferenceString("/reference/diagnostic-criteria-en.txt");
        assertThat(text).isNotBlank();
        assertThat(text).contains(
                "HIRA Public Notice No. 2025-132",
                "SCORE-SEL-01",
                "WHO-THR-01",
                "Ward's Triangle",
                "Denosumab (Prolia)"
        );
    }

    @Test
    void bundledTreatmentOptionsCanBeRead() throws Exception {
        String text = DexaMainView.loadReferenceString("/reference/osteoporosis-treatment-options.txt");
        assertThat(text).isNotBlank();
        assertThat(text).contains(
                "골다공증 치료 옵션 요약",
                "위험도 분류가 약제 선택을 결정",
                "골흡수억제제 (Antiresorptives)",
                "골형성촉진제 (Anabolics)",
                "순차 치료 (Sequencing)"
        );
    }

    @Test
    void bundledIndicationsChecklistCanBeRead() throws Exception {
        String text = DexaMainView.loadReferenceString("/reference/dxa-indications-checklist.txt");
        assertThat(text).isNotBlank();
        assertThat(text).contains(
                "골밀도검사(DXA) 적응증 — 체크리스트",
                "임상 적응증 (ISCD 2023)",
                "골 소실 관련 질환·약물",
                "국내 급여 대상",
                "급여 횟수·간격"
        );
    }
}
