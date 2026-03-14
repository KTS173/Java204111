package mygame.vocab;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Vocabulary {
    private String englishWord;
    private String correctTranslation;
    private String[] wrongTranslations;

    public Vocabulary(String englishWord, String correctTranslation, String[] wrongTranslations) {
        this.englishWord = englishWord;
        this.correctTranslation = correctTranslation;
        this.wrongTranslations = wrongTranslations;
    }

    public String getEnglishWord() {
        return englishWord;
    }

    public String getCorrectTranslation() {
        return correctTranslation;
    }

    public String[] getWrongTranslations() {
        return wrongTranslations;
    }

    public List<String> getAllChoicesShuffled() {
        List<String> list = new ArrayList<>();
        list.add(correctTranslation);
        Collections.addAll(list, wrongTranslations);
        Collections.shuffle(list);
        return list;
    }
}
