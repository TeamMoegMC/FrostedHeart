/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.climate.gamedata.climate;

import com.google.common.collect.ImmutableList;
import com.teammoeg.chorda.io.CodecUtil;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import com.teammoeg.chorda.io.NBTSerializable;
import com.teammoeg.chorda.math.BaseRandomSource;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.content.climate.ClimateCover;
import com.teammoeg.frostedheart.content.climate.event.ClimateCommonEvents;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.DayClimateData.HourData;
import com.teammoeg.frostedheart.content.climate.network.FHClimatePacket;
import com.teammoeg.frostedheart.content.climate.network.FHWhiteCurtainSnapshotPacket;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import lombok.Setter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Climate Data Capability attached to a world.
 * Currently, only attached to the Overworld dimension.
 * <p>
 * The overarching idea is by dividing continuous time into blocks called {@link InterpolationClimateEvent}
 * Each temperature event is either a cold period, calm period, or warm period.
 * The temperature event stream will grow and trim automatically {@link #trimTempEventStream()}
 * <p>
 * Note that the temperature provided here is not layered with environment temperature like
 * dimension, biome, block, light level, or time in day (sunshine).
 * We only provide a baseline climate temperature controlled by temperature events.
 * The granularity of temperature is by game hour (50 seconds, or 1000 ticks) to ensure performance.
 * <p>
 * Users should use the explicit interfaces with either a client side or server side world instance:
 * <p>
 * {@link #getTemp(LevelAccessor world)}
 * returns the climate temperature at current hour.
 * <p>
 * {@link #getFutureTemp(LevelAccessor world, int deltaHours)}
 * returns the climate temperature after deltaHours.
 * <p>
 * {@link #getFutureTemp(LevelAccessor world, int deltaDays, int deltaHours)}
 * returns the climate temperature after deltaDays and deltaHours.
 * <p>
 * To ensure time synchronization, we also implemented {@link WorldClockSource} as a universal timestamp generator.
 * Hence, the clock source is updated each second on server side:
 * {@link ClimateCommonEvents#onServerTick(TickEvent.LevelTickEvent)}
 * <p>
 * To improve performance, we introduced a cache system for temperature data for {@link #DAY_CACHE_LENGTH} days.
 * Hence, the cache is updated each second on server side:
 * {@link ClimateCommonEvents#onServerTick(TickEvent.LevelTickEvent)}
 * <p>
 *
 * @author yuesha-yc
 * @author khjxiaogu
 * @author JackyWangMislantiaJnirvana
 * @author Lyuuke
 */
public class WorldClimate implements NBTSerializable {

    public static final int DAY_CACHE_LENGTH = 8;
    /**
     * How many climate hours getLastSnowEndHour and getNextSnowStartHour search back and ahead.
     */
    public static final int SNOW_SEARCH_HOURS = 24;
    private static final long SECONDS_PER_HOUR = 50L;


    protected WorldClockSource clockSource;
    protected LinkedList<DayClimateData> dailyTempData;
    protected List<ClimateEventTrack> tracks=new ArrayList<>();
    protected List<WhiteCurtainInfo> whitecurtains=new ArrayList<>();

    protected long lasthour = -1;
    protected int hourInDay = 0;
    protected DayClimateData daycache;
    protected Long2ObjectOpenHashMap<WhiteCurtainCacheEntry> whitecurtainCache=new Long2ObjectOpenHashMap<>();
    protected long whiteCurtainGeneration;
    private final CoveredClimateHistory coveredClimate = new CoveredClimateHistory();
    private boolean clockDiscontinuityPending;
    protected long lastday = -1;
    private boolean isInitialEventAdded;
    @Setter
    private transient long seed;
    WeatherForecast forecast=new WeatherForecast();
    /** Whether the forecast bar's current cell is cold (-1), normal (0) or warm (1), and since when in climate seconds. */
    private int bandSign;
    private long bandStart;
    
	/**
     * Get ClimateData attached to this world
     *
     * @param world server or client
     * @return An instance of ClimateData exists on the world, otherwise return null
     */
    @Nullable
    public static WorldClimate get(LevelAccessor world) {
    	WorldClimate wc= getCapability(world).orElse(null);
    	if(wc!=null&&world instanceof ServerLevel sl)
    		wc.setSeed(sl.getSeed());
    	return wc;
    }

    /**
     * Get ClimateData attached to this world
     *
     * @param world server or client
     * @return An instance of ClimateData if data exists on the world, otherwise return empty.
     */
    public static LazyOptional<WorldClimate> getCapability(@Nullable LevelAccessor world) {
        return FHCapabilities.CLIMATE_DATA.getCapability(world);
    }

    public static int getDay(LevelAccessor world) {
    	return getCapability(world).map(t->t.clockSource.getDate()).orElse(0);
    }

    public static int getFirstHourGreaterThan(LevelAccessor world, int withinHours, float highTemp) {
        int firstHour = 0;
        for (float f : getFutureTempIterator(get(world), 0)) {
            if (f > highTemp)
                return firstHour;
            firstHour++;
            if (firstHour > withinHours) break;
        }
        return -1;
    }

    /**
     * Get the number of hours after temperature first reach below lowTemp.
     *
     * @param world       instance
     * @param withinHours within how many hours to check
     * @param lowTemp     the temperature to check
     * @return number of hours after temperature first reach below lowTemp.
     * Return -1 if such hour not found within limit.
     */
    public static int getFirstHourLowerThan(LevelAccessor world, int withinHours, float lowTemp) {
        int firstHour = 0;
        for (float f : getFutureTempIterator(get(world), 0)) {
            if (f < lowTemp)
                return firstHour;
            firstHour++;
            if (firstHour > withinHours) break;
        }
        return -1;
    }

    private static boolean getFutureBlizzard(WorldClimate data, int deltaDays, int deltaHours) {
    	if(data==null)
    		return false;
        if (deltaDays < 0 || deltaDays > DAY_CACHE_LENGTH) {
            return false;
        }
        if (deltaHours < 0 || deltaHours >= 24)
            throw new IllegalArgumentException("Hours must be in range [0,24)");
        if (data.dailyTempData.size() <= DAY_CACHE_LENGTH) { //this rarely happens, but for safety
            data.populateDays();
        }
        return data.dailyTempData.get(deltaDays + 1).isBlizzard(deltaHours);
    }

    private static boolean getFutureSnow(WorldClimate data, int deltaDays, int deltaHours) {
    	if(data==null)
    		return false;
        if (deltaDays < 0 || deltaDays > DAY_CACHE_LENGTH) {
            return false;
        }
        if (deltaHours < 0 || deltaHours >= 24)
            throw new IllegalArgumentException("Hours must be in range [0,24)");
        if (data.dailyTempData.size() <= DAY_CACHE_LENGTH) { //this rarely happens, but for safety
            data.populateDays();
        }
        return data.dailyTempData.get(deltaDays + 1).isSnow(deltaHours);
    }
    public static Iterable<ClimateResult> getFutureClimateIterator(WorldClimate data, int deltaHours) {
        long thours = data.clockSource.getHours() + deltaHours;
        long ddate = thours / 24 - data.clockSource.getDate() + 1;
        long dhours = thours % 24;
        if (data.dailyTempData.size() <= DAY_CACHE_LENGTH) { //this rarely happens, but for safety
            data.populateDays();
        }
        if (ddate < 0 || dhours < 0 || ddate >= DAY_CACHE_LENGTH) return ImmutableList.of();
        return () -> new Iterator<ClimateResult>() {
            int curddate = (int) ddate;
            int curdhours = (int) (dhours - 1);

            @Override
            public boolean hasNext() {
                return curddate < DAY_CACHE_LENGTH;
            }

            @Override
            public ClimateResult next() {
                if (!hasNext()) return null;
                curdhours++;
                if (curdhours >= 24) {
                    curdhours = 0;
                    curddate++;
                }

                return data.dailyTempData.get(curddate).getClimate(curdhours);
            }

        };
    }

    /**
     * Retrieves hourly updated temperature from cache
     * If exceeds cache size, return NaN
     * Useful in long range weather forecast
     *
     * @param world      world instance
     * @param deltaHours delta hours from now to forecast;
     * @return temperature at hour at index
     */
    public static float getFutureTemp(LevelAccessor world, int deltaHours) {

        return getCapability(world).map(t->t.getFutureTemp(deltaHours)).orElse(0f);
    }

    /**
     * Retrieves hourly updated temperature from cache.
     * Useful in weather forecast.
     *
     * @param world      world instance
     * @param deltaDays  delta days from now to forecast
     * @param deltaHours in that day to forecast
     * @return temperature at hour at index. If exceeds cache size, return NaN.
     */
    public static float getFutureTemp(LevelAccessor world, int deltaDays, int deltaHours) {
        return getFutureTemp(get(world), deltaDays, deltaHours);
    }

    /**
     * Retrieves hourly updated temperature from cache
     * Useful in weather forecast
     *
     * @param data       an instance of ClimateData
     * @param deltaDays  delta days from now to forecast
     * @param deltaHours in that day to forecast
     * @return temperature at hour at index. If exceeds cache size, return NaN.
     */
    private static float getFutureTemp(WorldClimate data, int deltaDays, int deltaHours) {
    	if(data==null)
    		return 0;
        if (deltaDays < -1 || deltaDays > DAY_CACHE_LENGTH) {
            return Float.NaN;
        }
        if (deltaHours < 0 || deltaHours >= 24)
            throw new IllegalArgumentException("Hours must be in range [0,24)");
        if (data.dailyTempData.size() <= DAY_CACHE_LENGTH) { //this rarely happens, but for safety
            data.populateDays();
        }
        return data.dailyTempData.get(deltaDays + 1).getTemp(deltaHours);
    }
    
    /**
     * Retrieves hourly updated temperature from cache
     * Useful in weather forecast
     *
     * @param data       an instance of ClimateData
     * @param deltaDays  delta days from now to forecast
     * @param deltaHours in that day to forecast
     * @return temperature at hour at index. 
     */
    private static ClimateResult getFutureClimate(WorldClimate data, int deltaDays, int deltaHours) {
    	if(data==null)
    		return ClimateResult.EMPTY;
        if (deltaDays < -1 || deltaDays > DAY_CACHE_LENGTH) {
            return ClimateResult.EMPTY;
        }
        if(deltaHours<0&&deltaDays<0) {
        	deltaHours+=24;
        }
        if (deltaHours < 0 || deltaHours >= 24)
            throw new IllegalArgumentException("Hours must be in range [0,24)");
        if (data.dailyTempData.size() <= DAY_CACHE_LENGTH) { //this rarely happens, but for safety
            data.populateDays();
        }
        return data.dailyTempData.get(deltaDays + 1).getClimate(deltaHours);
    }
    
    /**
     * Retrieves a iterator for future temperature until end of cache
     * Useful in long range weather forecast
     * Suitable for iteration
     *
     * @param data       climate data instance
     * @param deltaHours delta hours from now to forecast;
     * @return Iterable of temperature
     */
    public static Iterable<Float> getFutureTempIterator(WorldClimate data, int deltaHours) {
    	if(data==null)return Collections.emptyList();
        long thours = data.clockSource.getHours() + deltaHours;
        long ddate = thours / 24 - data.clockSource.getDate() + 1;
        long dhours = thours % 24;
        if (data.dailyTempData.size() <= DAY_CACHE_LENGTH) { //this rarely happens, but for safety
            data.populateDays();
        }
        if (ddate < 0 || dhours < 0 || ddate >= DAY_CACHE_LENGTH) return ImmutableList.of();
        return () -> new Iterator<Float>() {
            int curddate = (int) ddate;
            int curdhours = (int) (dhours - 1);

            @Override
            public boolean hasNext() {
                return curddate < DAY_CACHE_LENGTH;
            }

            @Override
            public Float next() {
                if (!hasNext()) return null;
                curdhours++;
                if (curdhours >= 24) {
                    curdhours = 0;
                    curddate++;
                }

                return data.dailyTempData.get(curddate).getTemp(curdhours);
            }

        };
    }
    
    public static long getHour(LevelAccessor world) {
        return getCapability(world).map(t->t.clockSource.getHours()).orElse(0L);
    }

    public static int getHourInDay(LevelAccessor world) {
        return getCapability(world).map(t->t.clockSource.getHourInDay()).orElse(0);
    }

    public static int getMonth(LevelAccessor world) {
        return getCapability(world).map(t->t.clockSource.getDate()).orElse(0);
    }

    public static long getSec(LevelAccessor world) {
        return getCapability(world).map(t->t.clockSource.getTimeSecs()).orElse(0L);
    }

    /**
     * Retrieves hourly updated temperature from cache
     * Useful in client-side tick-frequency temperature rendering
     *
     * @return temperature at current hour
     */
    public static float getTemp(LevelAccessor world,BlockPos pos) {
        WorldClimate data = getCapability(world).orElse(null);
        if (data == null) {
            return 0f;
        }
        return data.getTemp(pos);
    }

    /**
     * 被 {@code cover} 个不透光满方块覆盖处的气候；0 覆盖等于 {@link #getTemp(LevelAccessor, BlockPos)}。
     * <p>
     * Climate reaching a place under {@code cover} opaque full blocks; zero cover is
     * {@link #getTemp(LevelAccessor, BlockPos)}.
     */
    public static float getCoveredTemp(LevelAccessor world, BlockPos pos, int cover) {
        WorldClimate data = getCapability(world).orElse(null);
        if (data == null) {
            return 0f;
        }
        return data.getCoveredTemp(pos, cover);
    }

    /**
     * Retrieves hourly updated wind from cache
     * Useful in client-side tick-frequency temperature rendering
     *
     * @return wind level at current hour, range 0-100
     */
    public static int getWind(LevelAccessor world) {
        return getCapability(world).map(t->t.getWind()).orElse(0);
    }

    /**
     * Retrieves daily updated humidity from cache
     * Useful in client-side tick-frequency temperature rendering
     *
     * @return humidity level at current hour, range 0-50
     */
    public static float getHumidity(LevelAccessor world) {
        return getCapability(world).map(t->t.getHumidity()).orElse(0F);
    }

    public static long getWorldDay(LevelAccessor w) {
        return getCapability(w).map(t->t.getDay()).orElse(0L);
    }

    /**
     * Retrieves hourly updated temperature from cache
     * Useful in client-side tick-frequency temperature rendering
     *
     * @return temperature at current hour
     */
    public static boolean isBlizzard(LevelAccessor world) {
        return getCapability(world).map(t->t.getHourData().getType().isBlizzard()).orElse(false);
    }

    public static boolean isCloudy(LevelAccessor world) {
        return getCapability(world).map(t->t.getHourData().getType().isCloudy()).orElse(false);
    }
	public static ClimateType getClimate(LevelAccessor world) {
		return getCapability(world).map(t->t.getHourData().getType()).orElse(ClimateType.NONE);
	}
	public static ClimateType getClimate(LevelAccessor world,ChunkPos pos) {
		return getCapability(world).map(t->t.getClimate(pos)).orElse(ClimateType.NONE);
	}
    public static ClimateType getClimate(LevelAccessor world, BlockPos pos) {
        return getClimate(world, new ChunkPos(pos));
    }
    /**
     * Retrieves hourly updated temperature from cache
     * If exceeds cache size, return NaN
     * Useful in long range weather forecast
     *
     * @param world      world instance
     * @param deltaHours delta hours from now to forecast;
     * @return temperature at hour at index
     */
    public static boolean isFutureBlizzard(LevelAccessor world, int deltaHours) {
        WorldClimate data = get(world);
        if(data==null)return false;
        long thours = data.clockSource.getHours() + deltaHours;
        long ddate = thours / 24 - data.clockSource.getDate();
        long dhours = thours % 24;
        return getFutureBlizzard(data, (int) ddate, (int) dhours);
    }

    /**
     * Retrieves hourly updated temperature from cache.
     * Useful in weather forecast.
     *
     * @param world      world instance
     * @param deltaDays  delta days from now to forecast
     * @param deltaHours in that day to forecast
     * @return temperature at hour at index. If exceeds cache size, return NaN.
     */
    public static boolean isFutureBlizzard(LevelAccessor world, int deltaDays, int deltaHours) {
        return getFutureBlizzard(get(world), deltaDays, deltaHours);
    }
    /**
     * Retrieves hourly updated temperature from cache
     * If exceeds cache size, return NaN
     * Useful in long range weather forecast
     *
     * @param world      world instance
     * @param deltaHours delta hours from now to forecast;
     * @return temperature at hour at index
     */
    public static boolean isFutureSnow(LevelAccessor world, int deltaHours) {
        WorldClimate data = get(world);
        if(data==null)return false;
        long thours = data.clockSource.getHours() + deltaHours;
        long ddate = thours / 24 - data.clockSource.getDate();
        long dhours = thours % 24;
        return getFutureSnow(data, (int) ddate, (int) dhours);
    }

    /**
     * Retrieves hourly updated temperature from cache.
     * Useful in weather forecast.
     *
     * @param world      world instance
     * @param deltaDays  delta days from now to forecast
     * @param deltaHours in that day to forecast
     * @return temperature at hour at index. If exceeds cache size, return NaN.
     */
    public static boolean isFutureSnow(LevelAccessor world, int deltaDays, int deltaHours) {
        return getFutureSnow(get(world), deltaDays, deltaHours);
    }
    /*public static boolean isSnowing(LevelAccessor world) {
        return getCapability(world).map(t->t.getHourData().getType().isSnowy()).orElse(false);
    }*/

    public static boolean isSun(LevelAccessor world) {
        return getCapability(world).map(t->t.getHourData().getType().isSunny()).orElse(false);
    }
    public static boolean isSnowing(LevelAccessor world,ChunkPos pos) {
        return getCapability(world).map(t->t.getClimate(pos).isSnowy()).orElse(false);
    }

    public static boolean isBlizzard(LevelAccessor world,ChunkPos pos) {
        return getCapability(world).map(t->t.getClimate(pos).isBlizzard()).orElse(false);
    }
    public WorldClimate() {
        this(FHConfig.SERVER.CLIMATE.longTermTrackCount.get());
    }

    WorldClimate(int trackCount) {
        clockSource = new WorldClockSource();
        dailyTempData = new LinkedList<>();
        for(int i = 0; i < trackCount; i++)
        	tracks.add(new ClimateEventTrack());
    }

    public void addInitTempEvent(ServerLevel w) {
        for(ClimateEventTrack track:tracks)
        	track.clear();
        this.dailyTempData.clear();
        coveredClimate.clear();
        long s = clockSource.secs;
//    	this.tempEventStream.add(new TempEvent(s-60*50,s-45*50,-5,s+32*50,-23,s+100*50,s+136*50,true));
        //model : 8->0 : 0->-30 : -30->-50= 1 : 2 : 2
        int f12cptime = 12 * 50;//1/2 storm period time
        long warmpeak = s + 56 * 50;//warm period time-1/4 storm period time
        long coldpeak = warmpeak + 3 * f12cptime;
        long coldend = coldpeak + f12cptime;
        //this.tempEventStream.add(new TempEvent(s-2*50,s+12*50,0,s+24*50,0,s+36*50,s+42*50,true,true));
        this.tracks.get(0).appendTempEvent(new InterpolationClimateEvent(s, warmpeak, 8, coldpeak, -50, coldend, coldend + 72 * 50, true, true));
        if(tracks.size()>1) {
        	for(int i=1;i<tracks.size();i++)
        		this.tracks.get(i).appendTempEvent(new EmptyClimateEvent(s,coldend + 72 * 50));
        }
        lasthour = -1;
        lastday = -1;
        this.updateCache(w);
        updateForecast(clockSource.getHours());
    }







    private RandomSource createRandomSource(long currentTime) {
        return new BaseRandomSource(currentTime^0xBCAD6553AFAB0721L^seed);
    }
    /**
     * Used to populate daily cache.
     *
     * @param day       give in absolute date relative to clock source.
     * @param lastnoise prev noise level
     * @param lasthumid prev humidity
     * @return a newly computed instance of DayTemperatureData for the day specified.
     */
    private DayClimateData generateDay(long day, float lastnoise, float lasthumid,int lastWind) {
        DayClimateData dtd = new DayClimateData();
       
        long startTime = day * 1200;
        long currentTime=this.clockSource.getTimeSecs();
        RandomSource rnd =createRandomSource(currentTime);
        dtd.day = day;
        dtd.dayNoise = (float) Mth.clamp(rnd.nextGaussian() * 5 + lastnoise, -5d, 5d);
        dtd.dayHumidity = (float) Mth.clamp(rnd.nextGaussian() * 5 + lasthumid, 0d, 50d);
        for (int i = 0; i < 24; i++) {
        	float min=0,max=0;
        	ClimateType finalClimate=ClimateType.NONE;
        	long time=startTime + i * 50;
        	for(ClimateEventTrack track:tracks) {
        		ClimateResult temp = track.computeTemp(rnd.fork(),currentTime, time);
        		finalClimate=temp.climate().merge(finalClimate);
        		float ctemp=temp.temperature();
        		if(ctemp<min) {
        			min=ctemp;
        		}
        		if(ctemp>max) {
        			max=ctemp;
        		}
        	}

            dtd.setTemp(i, max+min); // Removed daynoise
            dtd.setType(i, finalClimate);
        }
        // Forked after the hours so the wind noise leaves the temperatures and climate types unchanged.
        RandomSource windRandom = rnd.fork();
        int wind = lastWind;
        for (int i = 0; i < 24; i++) {
            wind = getWind(windRandom, wind, dtd.getType(i), dtd.getTemp(i));
            dtd.setWind(i, wind);
        }
        return dtd;
    }
    private int getWind(RandomSource rnd,int lastWind,ClimateType climate,float temp) {
        int baseWind = 0;
        switch (climate) {
            case NONE: {
                baseWind = 0;
                break;
            }
            case SNOW: {
                baseWind = 50;
                break;
            }
            case SUN: {
                baseWind = 30;
                break;
            }
            case CLOUDY: {
                baseWind = 40;
                break;
            }
            case BLIZZARD: {
                baseWind = 90;
                break;
            }
            case SNOW_BLIZZARD: {
                baseWind = 65;
            }
        }

        int noise = (int) (rnd.nextGaussian() * 3);
        int wind = (int) (baseWind * 0.5 + lastWind * 0.5);
        wind += noise;

        return Mth.clamp(wind, 0, 100);
    }



    public long getDay() {
        return clockSource.getDate();
    }


    public float getFutureTemp(int deltaHours) {
        long thours = this.clockSource.getHours() + deltaHours;
        long ddate = thours / 24 - this.clockSource.getDate();
        long dhours = thours % 24;
        if (dhours < 0) return 0;
        return getFutureTemp(this, (int) ddate, (int) dhours);
    }

    public ClimateResult getFutureClimate(int deltaHours) {
        long thours = this.clockSource.getHours() + deltaHours;
        long ddate = thours / 24 - this.clockSource.getDate();
        long dhours = thours % 24;
        if (dhours < 0) return ClimateResult.EMPTY;
        return getFutureClimate(this, (int) ddate, (int) dhours);
    }
    
    public HourData getHourData() {
    	if(daycache!=null)
    		return daycache.getData(hourInDay);
    	return new HourData(ClimateType.NONE);
    }

    public long getSec() {
        return clockSource.getTimeSecs();
    }

    public long getClockDayTime() {
        return clockSource.getSourceDayTime();
    }
    public ClimateResult getClimateOfWhiteCurtain(ChunkPos pos) {
    	for(WhiteCurtainInfo wci:whitecurtains) {
    		if(wci.isAffected(pos)) {
    			return wci.getClimate(getSec(), pos);
    		}
    	}
    	return ClimateResult.EMPTY;
    }
    private ClimateResult getCachedClimateOfWhiteCurtain(ChunkPos pos) {
        return getCachedClimateOfWhiteCurtain(pos.x, pos.z);
    }
    private ClimateResult getCachedClimateOfWhiteCurtain(int chunkX, int chunkZ) {
        long now = getSec();
        long key = ChunkPos.asLong(chunkX, chunkZ);
        WhiteCurtainCacheEntry cached = whitecurtainCache.get(key);
        if (cached != null && cached.generation == whiteCurtainGeneration && now < cached.validUntilSeconds) {
            return cached.climate;
        }
        ChunkPos pos = new ChunkPos(chunkX, chunkZ);
        ClimateResult climate = ClimateResult.EMPTY;
        long validUntil = Long.MAX_VALUE;
        for (WhiteCurtainInfo curtain : whitecurtains) {
            if (curtain.isAffected(pos)) {
                climate = WhiteCurtainFieldModel.sampleGameplay(curtain.descriptor(), now, pos);
                validUntil = WhiteCurtainFieldModel.nextGameplayTransition(curtain.descriptor(), now, pos);
                break;
            }
        }
        whitecurtainCache.put(key, new WhiteCurtainCacheEntry(climate, validUntil, whiteCurtainGeneration));
        return climate;
    }
    public ClimateType getClimate(ChunkPos pos) {
		ClimateResult cr=getCachedClimateOfWhiteCurtain(pos);
        return cr.climate().merge(this.getHourData().getType());
    }

    /**
     * The climate hour at which the last snow or storm at the position ended, searched over the SNOW_SEARCH_HOURS
     * before the current hour, or -1 when there was none. The current hour itself is not searched.
     */
    public long getLastSnowEndHour(ChunkPos pos) {
        for (int hoursBack = 1; hoursBack <= SNOW_SEARCH_HOURS; hoursBack++) {
            if (isSnowyHour(-hoursBack, pos)) {
                return clockSource.getHours() - hoursBack + 1;
            }
        }
        return -1;
    }

    /**
     * The climate hour at which the next snow or storm at the position starts, searched over the SNOW_SEARCH_HOURS
     * after the current hour, or -1 when there is none. The current hour itself is not searched.
     */
    public long getNextSnowStartHour(ChunkPos pos) {
        for (int hoursAhead = 1; hoursAhead <= SNOW_SEARCH_HOURS; hoursAhead++) {
            if (isSnowyHour(hoursAhead, pos)) {
                return clockSource.getHours() + hoursAhead;
            }
        }
        return -1;
    }

    /**
     * Whether it snows or storms at the position in the climate hour that is the given number of hours from the
     * current one, with a white curtain that covers the position sampled in the middle of that hour.
     */
    private boolean isSnowyHour(int deltaHours, ChunkPos pos) {
        ClimateType hourClimate = getFutureClimate(deltaHours).climate();
        long middleSeconds = (clockSource.getHours() + deltaHours) * SECONDS_PER_HOUR + SECONDS_PER_HOUR / 2;
        for (WhiteCurtainInfo curtain : whitecurtains) {
            if (curtain.isAffected(pos)) {
                hourClimate = WhiteCurtainFieldModel.sampleGameplay(curtain.descriptor(), middleSeconds, pos).climate()
                        .merge(hourClimate);
                break;
            }
        }
        return hourClimate.isSnowyOrBlizzard();
    }
    public float getTemp(BlockPos pos) {
    	if(daycache!=null) {
			ClimateResult cr = getCachedClimateOfWhiteCurtain(pos.getX() >> 4, pos.getZ() >> 4);
    		return Math.min(daycache.getTemp(hourInDay), cr.temperature());
    	}
    	return 0;
    }

    /**
     * The open-air climate of this place, low-pass filtered by its cover. A white curtain that still exists keeps its
     * past hours in the filter; one already pruned no longer does.
     */
    public float getCoveredTemp(BlockPos pos, int cover) {
        if (cover <= 0 || daycache == null) return getTemp(pos);
        int chunkX = pos.getX() >> 4, chunkZ = pos.getZ() >> 4;
        WhiteCurtainInfo curtain = affectingWhiteCurtain(chunkX, chunkZ);
        ChunkPos chunk = new ChunkPos(chunkX, chunkZ);
        float covered = coveredClimate.covered(cover, ClimateCover.limit(), clockSource.getHours(),
                curtain == null ? Long.MIN_VALUE : chunk.toLong(), whiteCurtainGeneration,
                curtain == null
                        ? OPEN_CLIMATE
                        : (hour, global) -> Math.min(global, WhiteCurtainFieldModel.sampleGameplay(
                                curtain.descriptor(), hour * WorldClockSource.secondsPerHour, chunk).temperature()));
        return Float.isNaN(covered) ? getTemp(pos) : covered;
    }

    /** Local climate of a chunk no white curtain reaches, as {@link #getTemp(BlockPos)} composes it. */
    private static final CoveredClimateHistory.LocalClimate OPEN_CLIMATE =
            (hour, global) -> Math.min(global, ClimateResult.EMPTY.temperature());

    /**
     * Climate reaching cover 0 through {@code limit} in a chunk no white curtain reaches; index 0 is the open air.
     * Every such chunk shares this table.
     */
    public float[] openCoveredClimates(int limit) {
        float[] result = new float[limit + 1];
        float open = daycache == null ? 0 : Math.min(daycache.getTemp(hourInDay), ClimateResult.EMPTY.temperature());
        result[0] = open;
        for (int cover = 1; cover <= limit; cover++) {
            float covered = daycache == null ? Float.NaN : coveredClimate.covered(cover, limit, clockSource.getHours(),
                    Long.MIN_VALUE, whiteCurtainGeneration, OPEN_CLIMATE);
            result[cover] = Float.isNaN(covered) ? open : covered;
        }
        return result;
    }

    /** Climate reaching cover 0 through {@code limit} in one chunk, white curtain included. */
    public float[] coveredClimates(int chunkX, int chunkZ, int limit) {
        float[] result = new float[limit + 1];
        BlockPos pos = new BlockPos(chunkX << 4, 0, chunkZ << 4);
        for (int cover = 0; cover <= limit; cover++) result[cover] = getCoveredTemp(pos, cover);
        return result;
    }

    /** Whether a white curtain reaches this chunk, so its climate differs from {@link #openCoveredClimates}. */
    public boolean hasWhiteCurtainAt(int chunkX, int chunkZ) {
        return affectingWhiteCurtain(chunkX, chunkZ) != null;
    }

    private WhiteCurtainInfo affectingWhiteCurtain(int chunkX, int chunkZ) {
        if (whitecurtains.isEmpty()) return null;
        ChunkPos pos = new ChunkPos(chunkX, chunkZ);
        for (WhiteCurtainInfo curtain : whitecurtains)
            if (curtain.isAffected(pos)) return curtain;
        return null;
    }

    /** The global climate of an absolute climate hour still held in the day cache, else the current hour's. */
    private double globalTemperatureAtHour(long hour) {
        long day = Math.floorDiv(hour, WorldClockSource.hoursPerDay);
        int hourOfDay = (int) Math.floorMod(hour, WorldClockSource.hoursPerDay);
        for (DayClimateData data : dailyTempData)
            if (data.day == day) return data.getTemp(hourOfDay);
        return daycache == null ? 0 : daycache.getTemp(hourInDay);
    }
    public int getWind() {
    	if(daycache!=null)
    		return daycache.getWind(hourInDay);
    	return 0;
    }
    public float getHumidity() {
        if (daycache!=null)
            return daycache.dayHumidity;
        return 0;
    }


    /**
     * Populate daily cache to DAY_CACHE_LENGTH.
     */
    protected void populateDays() {
        if (dailyTempData.isEmpty()) {
            dailyTempData.offer(generateDay(clockSource.getDate(), 0, 0,30));
        }
        while (dailyTempData.size() <= DAY_CACHE_LENGTH) {
            DayClimateData last = dailyTempData.peekLast();
            dailyTempData.offer(generateDay(last.day + 1, last.dayNoise, last.dayHumidity,last.getWind(23)));
        }
    }

    /**
     * Read cache during serialization.
     */
    protected void readCache() {
        long hours = clockSource.getHours();
        long date = clockSource.getDate();
        updateDayCache(date);
        updateHourCache(hours);
        updateForecast(clockSource.getHours());
    }

    public void rebuildCache(ServerLevel w) {
        this.dailyTempData.clear();
        lasthour = -1;
        lastday = -1;
        this.populateDays();
        this.updateCache(w);
        updateForecast(clockSource.getHours());
    }

    /** Draws the forecast anew and notes when its current cell turns cold, warm or back to normal. */
    private void updateForecast(long hours) {
        forecast.updateFrames(hours, this.getFrames());
        int sign = Integer.signum(currentBand(forecast.getFrames()));
        if (sign != bandSign) {
            bandSign = sign;
            bandStart = clockSource.getTimeSecs();
        }
    }

    public List<ForecastFrame> getFrames(){
    	return WeatherForecast.getFrames(getFutureClimateIterator(this,0),this.getFutureClimate(-1), (int) (120 - clockSource.getHours()%3));
    }

    public void resetTempEvent(ServerLevel w) {
        for(ClimateEventTrack track:tracks)
        	track.clear();
        this.dailyTempData.clear();
        lasthour = -1;
        lastday = -1;
        this.populateDays();
        this.updateCache(w);
        updateForecast(clockSource.getHours());
    }




    @Override
    public String toString() {
    	StringBuilder sb=new StringBuilder("clockSource=");
    	sb.append(clockSource);
    	sb.append("\n");
    	sb.append("daycache=");
    	for(DayClimateData t:dailyTempData){
    		for(HourData data:t.hourData) {
    			sb.append(data.getTemp()).append(",");
    		}
    	}
    	sb.append("\n");
    	sb.append("tracks:\n");
    	for(ClimateEventTrack i:tracks) {
    		sb.append(i).append("\n");
    	}
    	sb.append(forecast);
    	sb.append("white curtain:\n");
    	for(WhiteCurtainInfo i:whitecurtains) {
    		sb.append(i).append("\n");
    	}
        return sb.toString();
    }

    /**
     * Trims all TempEvents that end before current time and a day.
     * Called every second in server world tick loop.
     */
    public void trimTempEventStream() {
    	for(ClimateEventTrack track:tracks)
    		track.tempEventStreamTrim(this.clockSource.getTimeSecs() - 1200);
    }
    public void clearWhiteCurtain() {
		if (!whitecurtains.isEmpty()) {
			whitecurtains.clear();
			invalidateWhiteCurtainCache();
		}
    }

    public boolean clearWhiteCurtain(ServerLevel level) {
        if (whitecurtains.isEmpty()) {
            return false;
        }
        clearWhiteCurtain();
        syncWhiteCurtains(level);
        return true;
    }

    private void invalidateWhiteCurtainCache() {
        whiteCurtainGeneration++;
        whitecurtainCache.clear();
    }

    boolean pruneInvalidWhiteCurtains(long climateSeconds) {
        if (!whitecurtains.removeIf(t -> t.isInvalid(climateSeconds))) {
            return false;
        }
        invalidateWhiteCurtainCache();
        return true;
    }

    public long getWhiteCurtainGeneration() {
        return whiteCurtainGeneration;
    }

    public List<WhiteCurtainDescriptor> getWhiteCurtainDescriptors() {
        return whitecurtains.stream().map(WhiteCurtainInfo::descriptor).toList();
    }
    /**
     * Check and refresh whole cache.
     * Sync updated data to client each hour.
     * Called every second in server world tick loop.
     *
     * @param serverWorld must be server side.
     */
    public void updateCache(ServerLevel serverWorld) {
        long hours = clockSource.getHours();
        final long secs = clockSource.getTimeSecs();
        if (pruneInvalidWhiteCurtains(secs)) {
            syncWhiteCurtains(serverWorld);
        }
        boolean hourChanged = hours != lasthour;
        if (hourChanged) {
            long date = clockSource.getDate();
            if (date != lastday) {
                updateDayCache(date);
            }
            updateHourCache(hours);
            coveredClimate.recordThrough(hours, ClimateCover.limit(), this::globalTemperatureAtHour);
            whitecurtainCache.clear();
            if(forecast.shouldUpdateNewFrames(hours))
            	updateForecast(hours);
        }
        if (hourChanged || clockDiscontinuityPending) {
            for (ServerPlayer player : serverWorld.players()) {
                FHNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player),
                        new FHClimatePacket(this, player));
            }
        }
        clockDiscontinuityPending = false;
    }

    /* Serialization */

    /**
     * Keep the clock source going.
     * Called every second in server world tick loop.
     *
     * @param serverWorld must be server side.
     */
    public void updateClock(ServerLevel serverWorld) {
        clockDiscontinuityPending |= this.clockSource.update(serverWorld);
    }

    /**
     * Update daily cache.
     *
     * @param date in absolute days given by clock source.
     */
    private void updateDayCache(long date) {
        if (dailyTempData.isEmpty()) {
            dailyTempData.offer(new DayClimateData(date - 1));
        }
        while (dailyTempData.peek().day < date - 1) {
            dailyTempData.poll();
            DayClimateData last = dailyTempData.peekLast();
            dailyTempData.offer(generateDay(last.day + 1, last.dayNoise, last.dayHumidity,last.getWind(23)));
        }
        populateDays();
        daycache = dailyTempData.get(1);
        lastday = daycache.day;
        if (daycache.day != date) {
            clockSource.setDate(daycache.day);//Clock Source goes a little slow, so update.
        }
    }

    /**
     * Update hour cache.
     *
     * @param hours in absolute hours relative to clock source.
     */
    private void updateHourCache(long hours) {

        lasthour = hours;
        hourInDay = clockSource.getHourInDay();
    }


	@Override
	public void save(CompoundTag nbt, boolean isPacket) {
        clockSource.serialize(nbt);
        nbt.put("hourlyTempStream", CodecUtil.toNBTList(dailyTempData, DayClimateData.CODEC));
        nbt.put("whiteCurtainInfos", CodecUtil.toNBTList(whitecurtains, WhiteCurtainInfo.CODEC));
        nbt.putBoolean("isInitialEventAdded", isInitialEventAdded);
        if (!isPacket) {
            nbt.put("coveredClimate", coveredClimate.save());
            nbt.putInt("forecastBand", bandSign);
            nbt.putLong("forecastBandStart", bandStart);
            // The cached days were drawn from these events. Without them a reloaded world starts unrelated ones and its
            // weather jumps where the cached days end.
            ListTag savedTracks = new ListTag();
            for (ClimateEventTrack track : tracks) {
                CompoundTag savedTrack = new CompoundTag();
                track.save(savedTrack);
                savedTracks.add(savedTrack);
            }
            nbt.put("climateTracks", savedTracks);
        }
	}

	@Override
	public void load(CompoundTag nbt, boolean isPacket) {
        clockSource.deserialize(nbt);
        dailyTempData.clear();
        dailyTempData.addAll(CodecUtil.fromNBTList(nbt.getList("hourlyTempStream", Tag.TAG_COMPOUND), DayClimateData.CODEC));
        whitecurtains.clear();
        whitecurtains.addAll(CodecUtil.fromNBTList(nbt.getList("whiteCurtainInfos", Tag.TAG_COMPOUND), WhiteCurtainInfo.CODEC));
        invalidateWhiteCurtainCache();
        setInitialEventAdded(nbt.getBoolean("isInitialEventAdded"));
        if (!isPacket) {
            coveredClimate.load(nbt.getCompound("coveredClimate"));
            bandSign = nbt.getInt("forecastBand");
            bandStart = nbt.getLong("forecastBandStart");
            // Before readCache, which may draw another day. A save without them has empty tracks that start anew.
            ListTag savedTracks = nbt.getList("climateTracks", Tag.TAG_COMPOUND);
            for (int i = 0; i < tracks.size(); i++) tracks.get(i).load(savedTracks.getCompound(i));
        }
        readCache();
	}

	public boolean isInitialEventAdded() {
		return isInitialEventAdded;
	}

	public void setInitialEventAdded(boolean isInitialEventAdded) {
		this.isInitialEventAdded = isInitialEventAdded;
	}

	public void appendTempEvent(int track,ClimateEventProvider event) {

        
		tracks.get(track).appendTempEvent(this::createRandomSource,event);
		
	}
	public int getTrackSize() {
		return tracks.size();
	}

	public short[] getForecastFrames(ChunkPos pos) {
		for(WhiteCurtainInfo wci:whitecurtains) {
			if(wci.isAffected(pos)) {
				return wci.getFrames(this,clockSource.getTimeSecs(), pos);
			}
		}
		return forecast.getFrames();
	}

	/**
	 * 这个区块的预报栏在当前三小时格显示的冷暖等级，与玩家看到的色带一致：负数是寒潮色段，正数是暖期色段，0 是常温。
	 * 这一格每三小时按前一小时的气温重画，两次重画之间不变，所以不一定等于当下气温的等级。
	 * <p>
	 * The band this chunk's forecast bar shows for the current three-hour cell, as the player sees it: negative is a
	 * cold band, positive a warm one, 0 normal. The cell is drawn anew every three hours from the temperature of the
	 * hour before and stays in between, so it may differ from the level of the current temperature.
	 */
	public int forecastBandNow(ChunkPos pos) {
		return currentBand(getForecastFrames(pos));
	}

	private static int currentBand(short[] frames) {
		if (frames == null || frames.length == 0) return 0;
		ForecastFrame frame = ForecastFrame.unpack(frames[0]);
		return frame == null ? 0 : frame.toState;
	}

	/**
	 * 这个区块的预报栏当前这一段冷色或暖色从什么时候开始（气候秒），常温时为 {@code -1}。预报栏上连成一段的冷色就是一场寒潮，
	 * 隔开的下一段是另一场；同一段里读到的值始终相同，重进存档也不变。只有白幕经过的区块显示的冷色取白幕自己的开始时间。
	 * <p>
	 * Since when, in climate seconds, this chunk's forecast bar has shown its current cold or warm band; {@code -1} in
	 * normal weather. One unbroken cold band is one cold wave and the next one after a gap is another, so every reading
	 * within a band is equal, also after the world was reloaded. A cold band that only chunks under a white curtain show
	 * takes the start of that curtain.
	 */
	public long forecastBandStart(ChunkPos pos) {
		int sign = Integer.signum(forecastBandNow(pos));
		if (sign == 0) return -1;
		if (sign == bandSign) return bandStart;
		for (WhiteCurtainInfo curtain : whitecurtains)
			if (curtain.isAffected(pos)) return curtain.descriptor().climate().getStartTime();
		return -1;
	}
	public boolean addWhiteCurtain(RandomSource rs,BlockPos center) {
		WhiteCurtainInfo wci=WhiteCurtainInfo.generateWhiteCurtain(rs, clockSource.getTimeSecs(), center);
		return tryAddWhiteCurtain(wci);
	}

	public boolean addWhiteCurtain(ServerLevel level, BlockPos center) {
		boolean added = addWhiteCurtain(level.random, center);
		if (added) {
			syncWhiteCurtains(level);
		}
		return added;
	}

    /** Add a debug curtain with optional target-chunk delay in climate seconds. */
    public boolean addDebugCurtain(ServerLevel level, BlockPos center, boolean force, int tier, Integer delay) {
        var info = WhiteCurtainInfo.generateWhiteCurtain(level.random, getSec(), center);
        if (tier != 0 || delay != null) {
            var descriptor = info.descriptor();
            var event = (InterpolationClimateEvent) descriptor.climate();
            Long arrival = delay == null ? null : getSec() + delay
                    - WhiteCurtainFieldModel.deltaSeconds(descriptor, new ChunkPos(center));
            info = new WhiteCurtainInfo(descriptor.affectedArea(), descriptor.moveDirection(),
                    event.forDebugCurtain(tier, arrival));
        }
        if (force) {
            whitecurtains.add(0, info);
            invalidateWhiteCurtainCache();
        } else if (!tryAddWhiteCurtain(info)) {
            return false;
        }
        syncWhiteCurtains(level);
        return true;
    }

	public void syncWhiteCurtains(ServerLevel level) {
		FHWhiteCurtainSnapshotPacket snapshot = new FHWhiteCurtainSnapshotPacket(this, level);
		for (ServerPlayer player : level.players()) {
			FHNetwork.INSTANCE.sendPlayer(player, snapshot);
		}
	}

	boolean tryAddWhiteCurtain(WhiteCurtainInfo wci) {
		for(WhiteCurtainInfo wcie:whitecurtains) {
			if(wcie.isIntersected(wci.descriptor().affectedArea())){
				return false;
			}
		}
		this.whitecurtains.add(wci);
		invalidateWhiteCurtainCache();
		return true;
	}

	public ClimateType getGlobalClimate() {
		return this.getHourData().getType();
	}


    public float getTemp(ChunkPos cp) {
        if(daycache!=null) {
            ClimateResult cr=getCachedClimateOfWhiteCurtain(cp);
            return Math.min(daycache.getTemp(hourInDay), cr.temperature());
        }
        return 0;
    }

    private record WhiteCurtainCacheEntry(ClimateResult climate, long validUntilSeconds, long generation) {
    }

}
