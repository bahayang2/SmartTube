package com.liskovsoft.smartyoutubetv2.tv.presenter;

import androidx.leanback.widget.ListRowPresenter;
import androidx.leanback.widget.HorizontalGridView;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;

public class CustomListRowPresenter extends ListRowPresenter {
    public CustomListRowPresenter() {
        super(ViewUtil.FOCUS_ZOOM_FACTOR, ViewUtil.FOCUS_DIMMER_ENABLED);
        setSelectEffectEnabled(ViewUtil.ROW_SELECT_EFFECT_ENABLED);
    }

    @Override
    protected void setVerticalPadding(ViewHolder holder) {
        super.setVerticalPadding(holder);
        HorizontalGridView row = holder.getGridView();
        MainUIData ui = MainUIData.instance(row.getContext());
        int extra = ui.getFocusPercent() - 110;
        if (extra <= 0 || !holder.isExpanded()) return;
        // Leanback pivots at the thumbnail center, so the caption grows downwards.
        float density = row.getResources().getDisplayMetrics().density;
        float caption = (36 + 22 * ui.getCardTitleLinesNum()) * ui.getTextPercent() / 100f;
        int top = ui.isFocusInfoEnabled() && ui.getTextPercent() >= 150 ? 0 : Math.round(60 * density * extra / 100f);
        int bottom = Math.round((60 + caption) * density * extra / 100f);
        row.setPadding(row.getPaddingLeft(), row.getPaddingTop() + top,
                row.getPaddingRight(), row.getPaddingBottom() + bottom);
    }
}
