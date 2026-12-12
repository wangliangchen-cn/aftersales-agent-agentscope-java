package com.example.aftersales;

import java.text.Normalizer;
import java.util.regex.Pattern;

/** 临时退款分流：只识别明确的退款、退钱和到账诉求。 */
public final class RefundIntentDetector {

    private static final Pattern REFUND_TERMS = Pattern.compile(
            "退款|退钱|退费|返款|返还(?:款|钱)|退回.{0,6}(?:钱|款|金额)"
                    + "|钱.{0,10}(?:退|到账|回来|返)|到账|可退金额|退多少钱|退多少"
                    + "|退到哪里|退到哪");

    private RefundIntentDetector() {
    }

    public static boolean isRefundQuestion(String question) {
        if (question == null || question.isBlank()) {
            return false;
        }
        String normalized = Normalizer.normalize(question, Normalizer.Form.NFKC)
                .replaceAll("\\s+", "");
        return REFUND_TERMS.matcher(normalized).find();
    }
}
