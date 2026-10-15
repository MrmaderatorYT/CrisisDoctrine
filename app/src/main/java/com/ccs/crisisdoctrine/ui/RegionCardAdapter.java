package com.ccs.crisisdoctrine.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.model.Region;

/**
 * The horizontal region dashboard: one pixel-art card per region, refreshed every
 * snapshot via DiffUtil (only cards whose displayed values changed are re-bound).
 * Tapping a card opens the order panel for that region.
 */
public class RegionCardAdapter extends ListAdapter<Region, RegionCardAdapter.CardViewHolder> {

    public interface OnRegionClickListener {
        void onRegionClick(String regionId);
    }

    private static final int DANGER_BADGE_THRESHOLD = 60;

    private static final DiffUtil.ItemCallback<Region> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<Region>() {
                @Override
                public boolean areItemsTheSame(@NonNull Region oldItem, @NonNull Region newItem) {
                    return oldItem.getId().equals(newItem.getId());
                }

                @Override
                public boolean areContentsTheSame(@NonNull Region oldItem, @NonNull Region newItem) {
                    return oldItem.getStabilityPercent() == newItem.getStabilityPercent()
                            && oldItem.getInsurgentPresencePercent() == newItem.getInsurgentPresencePercent()
                            && oldItem.hasGarrison() == newItem.hasGarrison()
                            && oldItem.isSupplyHub() == newItem.isSupplyHub()
                            && oldItem.hasConvoyEscort() == newItem.hasConvoyEscort()
                            && oldItem.getSupplyPercent() == newItem.getSupplyPercent();
                }
            };

    private final OnRegionClickListener clickListener;

    public RegionCardAdapter(OnRegionClickListener clickListener) {
        super(DIFF_CALLBACK);
        this.clickListener = clickListener;
    }

    @NonNull
    @Override
    public CardViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_region_card, parent, false);
        return new CardViewHolder(view, this);
    }

    @Override
    public void onBindViewHolder(@NonNull CardViewHolder holder, int position) {
        holder.bind(getItem(position));
    }

    static class CardViewHolder extends RecyclerView.ViewHolder {

        private final ImageView artView;
        private final ImageView garrisonBadge;
        private final ImageView supplyHubBadge;
        private final ImageView convoyBadge;
        private final ImageView dangerBadge;
        private final TextView nameView;
        private final ProgressBar stabilityBar;
        private final ProgressBar insurgencyBar;
        private final TextView supplyView;
        private int artRes;

        CardViewHolder(@NonNull View itemView, RegionCardAdapter adapter) {
            super(itemView);
            artView = itemView.findViewById(R.id.img_card_art);
            garrisonBadge = itemView.findViewById(R.id.img_card_garrison);
            supplyHubBadge = itemView.findViewById(R.id.img_card_supply_hub);
            convoyBadge = itemView.findViewById(R.id.img_card_convoy);
            dangerBadge = itemView.findViewById(R.id.img_card_danger);
            nameView = itemView.findViewById(R.id.txt_card_name);
            stabilityBar = itemView.findViewById(R.id.progress_card_stability);
            insurgencyBar = itemView.findViewById(R.id.progress_card_insurgency);
            supplyView = itemView.findViewById(R.id.txt_card_supply);

            itemView.setOnClickListener(v -> {
                int position = getBindingAdapterPosition();
                if (position != RecyclerView.NO_POSITION) {
                    adapter.clickListener.onRegionClick(adapter.getItem(position).getId());
                }
            });
        }

        void bind(Region region) {
            String name = RegionNames.resolve(itemView.getContext(), region.getNameKey());
            int stability = region.getStabilityPercent();
            int insurgency = region.getInsurgentPresencePercent();

            int nextArtRes = RegionArt.resolveByTerrain(region.getId(), region.getTerrain());
            if (artRes != nextArtRes) {
                artRes = nextArtRes;
                artView.setImageResource(nextArtRes);
            }
            setTextIfChanged(nameView, name);
            if (stabilityBar.getProgress() != stability) {
                stabilityBar.setProgress(stability);
            }
            // Supply is surfaced only when it is actually hurting, so the card stays readable and
            // a low number means "this is why the garrison here is not working".
            if (region.hasGarrison() && region.getSupplyPercent() < 70) {
                supplyView.setVisibility(View.VISIBLE);
                setTextIfChanged(supplyView, itemView.getContext().getString(
                        R.string.card_supply, region.getSupplyPercent()));
            } else {
                // Preserve the row's height; GONE lets the first card constrain the strip
                // before a later card needs its supply warning, clipping that card's bars.
                supplyView.setVisibility(View.INVISIBLE);
            }
            if (insurgencyBar.getProgress() != insurgency) {
                insurgencyBar.setProgress(insurgency);
            }
            garrisonBadge.setVisibility(region.hasGarrison() ? View.VISIBLE : View.GONE);
            supplyHubBadge.setVisibility(region.isSupplyHub() ? View.VISIBLE : View.GONE);
            convoyBadge.setVisibility(region.hasConvoyEscort() ? View.VISIBLE : View.GONE);
            dangerBadge.setVisibility(
                    insurgency >= DANGER_BADGE_THRESHOLD ? View.VISIBLE : View.GONE);

            CharSequence description = itemView.getContext()
                    .getString(R.string.cd_region_row, name, stability, insurgency);
            if (!TextUtils.equals(itemView.getContentDescription(), description)) {
                itemView.setContentDescription(description);
            }
        }

        private static void setTextIfChanged(TextView view, CharSequence value) {
            if (!TextUtils.equals(view.getText(), value)) {
                view.setText(value);
            }
        }
    }
}
