package com.glassprint.scanner.app.presentation.quizzes.helpers

import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion

object QuizHtmlGenerator {

    fun generateHtml(questions: List<QuizQuestion>, includeAnswers: Boolean): String {
        val title = if (includeAnswers) "Quiz &mdash; Answer Sheet" else "Quiz &mdash; Question Sheet"
        val sb = StringBuilder()
        sb.append(
            """<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body { background: #EBEBEB; font-family: Helvetica, Arial, sans-serif; padding: 16px; }
  .page { background: #fff; max-width: 640px; margin: 0 auto; padding: 36px 44px 44px; border-radius: 4px; box-shadow: 0 1px 4px rgba(0,0,0,.12); }
  .page-title { font-size: 20px; font-weight: bold; color: #111; margin-bottom: 8px; }
  .divider { border: none; border-top: 1.5px solid #333; margin-bottom: 20px; }
  .question-block { margin-bottom: 18px; padding-bottom: 14px; border-bottom: 1px solid #E0E0E0; }
  .question-block:last-child { border-bottom: none; margin-bottom: 0; }
  .q-header { display: flex; justify-content: space-between; align-items: baseline; margin-bottom: 4px; }
  .q-num { font-size: 12px; font-weight: bold; color: #333; }
  .q-cat { font-size: 10px; color: #999; }
  .q-text { font-size: 13px; font-weight: bold; color: #111; margin-bottom: 10px; margin-left: 4px; line-height: 1.45; }
  .option { display: flex; align-items: center; margin-bottom: 7px; }
  .opt-circle {
    width: 22px; height: 22px; min-width: 22px; border-radius: 50%;
    border: 1.5px solid #BDBDBD;
    display: flex; align-items: center; justify-content: center;
    font-size: 9px; font-weight: bold; color: #999;
    margin-right: 10px;
  }
  .opt-circle.correct { background: #1976D2; border-color: #1976D2; color: #fff; }
  .opt-text { font-size: 12px; color: #444; line-height: 1.4; }
  .opt-text.correct { color: #1976D2; font-weight: bold; }
</style>
</head>
<body>
<div class="page">
  <div class="page-title">$title</div>
  <hr class="divider">
"""
        )

        val labels = listOf("A", "B", "C", "D")
        questions.forEachIndexed { idx, q ->
            sb.append("""  <div class="question-block">""").append('\n')
            sb.append("""    <div class="q-header"><span class="q-num">Q${idx + 1}.</span><span class="q-cat">${q.category.esc()}</span></div>""").append('\n')
            sb.append("""    <div class="q-text">${q.question.esc()}</div>""").append('\n')
            q.options.forEachIndexed { optIdx, optText ->
                val isCorrect = includeAnswers && optIdx == q.correctAnswerIndex
                val circleClass = if (isCorrect) "opt-circle correct" else "opt-circle"
                val textClass = if (isCorrect) "opt-text correct" else "opt-text"
                sb.append("""    <div class="option"><div class="$circleClass">${labels[optIdx]}</div><div class="$textClass">${optText.esc()}</div></div>""").append('\n')
            }
            sb.append("""  </div>""").append('\n')
        }

        sb.append("""</div></body></html>""")
        return sb.toString()
    }

    private fun String.esc() = replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
